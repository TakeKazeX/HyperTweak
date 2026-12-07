package com.takekazex.hypertweak.hook.rules.systemui

import com.takekazex.hypertweak.hook.base.InstallPolicy
import android.animation.ObjectAnimator
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.DynamicHooker
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.PlatformLevel
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/**
 * 最近任务隐藏状态栏 (SystemUI): hides the collapsed status bar while the launcher's Recents is
 * shown. The bar stays visible while the gesture follows the finger, disappears on release into
 * Recents, and fades back in with the opening card when an app is launched from Recents.
 *
 * The launcher reports its gesture outcome to WM Shell (loaded in this process through the
 * `com.miui.wm.shell` shared library) via `IGestureStateUpdateCallback.onGestureStateUpdated(int)`;
 * `RecentsTransitionHandler` wraps the original callback in its single nested
 * `IGestureStateUpdateCallback.Stub` subclass, which is hooked here. Values are the launcher's
 * `StateNotifyUtils.sendStateToShell` mapping (801030308): 0/15 enter Recents (sent on release),
 * 3/6/12/14 are gesture-start and mid-gesture notifications, everything else leaves Recents.
 *
 * Hiding is purely visual (`View.transitionAlpha` on `PhoneStatusBarView`), so no window's
 * insets change and apps do not relayout. Any unknown state, a foreground app other than the
 * launcher reporting bar attributes, the switch turning off and hot reload all restore the bar.
 */
object RecentsStatusBarHooker : DynamicHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = enabled

    private const val TAG = "RecentsStatusBar"
    private const val HANDLER = "com.android.wm.shell.recents.RecentsTransitionHandler"
    private const val CALLBACK = "android.window.IGestureStateUpdateCallback"
    private const val COMMAND_QUEUE = "com.android.systemui.statusbar.CommandQueue"
    private const val STATUS_BAR_WINDOW = "com.android.systemui.statusbar.window.StatusBarWindowView"
    private const val STATUS_BAR_VIEW = "com.android.systemui.statusbar.phone.PhoneStatusBarView"
    private const val HOME = "com.miui.home"
    private const val ENTER_GRACE_MS = 1000L
    /** Longest wait for a launched app's own bar attributes before the bar is shown anyway. */
    private const val LAUNCH_HANDOFF_MS = 800L
    /** Matches the ~600 ms Recents card opening (appTransitionFinished lands at +620 ms). */
    private const val FOLLOW_MS = 560L
    private const val SHOW_MS = 200L

    private val enabled by hookSetting(false) { Preferences.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HIDE_STATUS_BAR, false) }
    private var bars: StatusBars? by generationState { null }
    private val main = Handler(Looper.getMainLooper())

    // Main-looper state.
    private var inRecents = false
    private var enteredAt = 0L
    /** Left Recents into an app; the bar stays hidden until that app reports its own bar attributes. */
    private var launching = false
    private val launchTimeout = Runnable {
        if (launching) {
            launching = false
            DebugLog.d(TAG, "app bar attributes did not arrive; show")
            apply()
        }
    }

    init {
        hostRecovery(HostRecoveryPhase.WINDOWS) { refreshSettings() }
    }

    override fun onHook() {
        if (!isMainProcess || !PlatformLevel.isOs4) return
        val callbackType = classLoader.loadClass(CALLBACK)
        val stub = classLoader.loadClass("$CALLBACK\$Stub")
        val handler = classLoader.loadClass(HANDLER)
        // The wrapper is anonymous and the shell jar ships without InnerClasses/EnclosingMethod
        // attributes, so neither declaredClasses nor enclosingClass sees it; probe the
        // compiler's numbered nested classes of the handler instead.
        val wrappers = (handler.declaredClasses.asSequence() + (1..64).asSequence().mapNotNull {
            runCatching { Class.forName("$HANDLER\$$it", false, classLoader) }.getOrNull()
        }).distinct().filter {
            stub.isAssignableFrom(it) && !Modifier.isAbstract(it.modifiers)
        }.toList()
        val wrapper = wrappers.singleOrNull() ?: error("expected one gesture-state wrapper, found ${wrappers.size}")
        val update = wrapper.getDeclaredMethod("onGestureStateUpdated", Int::class.javaPrimitiveType)
        check(callbackType.isAssignableFrom(wrapper))
        val viewType = classLoader.loadClass(STATUS_BAR_VIEW)
        check(View::class.java.isAssignableFrom(viewType))
        val attributes = classLoader.loadClass(COMMAND_QUEUE).declaredMethods.singleOrNull(::isAttributesCallback)
            ?: error("CommandQueue.onSystemBarAttributesChanged contract not found")

        update.hook {
            before { param ->
                val state = param.args.getOrNull(0) as? Int ?: return@before
                main.post { guarded("gesture state") { onState(state) } }
            }
        }
        attributes.hook {
            before { param ->
                val pkg = param.args.getOrNull(6) as? String ?: return@before
                if (pkg != HOME) main.post { guarded("bar attributes") { onForeground(pkg) } }
            }
        }
        bars = StatusBars(classLoader.loadClass(STATUS_BAR_WINDOW), viewType)
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) refreshSettings()
        else main.post { refreshSettings() }
        DebugLog.hookRegistered(TAG, "recents status bar fade via ${wrapper.name}")
    }

    private fun isAttributesCallback(method: Method): Boolean {
        val p = method.parameterTypes
        return method.name == "onSystemBarAttributesChanged" && p.size == 8 &&
            p[0] == Int::class.javaPrimitiveType && p[1] == Int::class.javaPrimitiveType && p[2].isArray &&
            p[3] == Boolean::class.javaPrimitiveType && p[6] == String::class.java
    }

    private fun onState(state: Int) {
        val decision = when (state) {
            // Gesture start (6/12) and mid-gesture (3/14): the bar stays until release decides.
            3, 6, 12, 14 -> "keep"
            0, 15 -> {
                inRecents = true
                enteredAt = SystemClock.uptimeMillis()
                "recents"
            }
            // recentTaskClick / noStartActivityAppOpen / toAnotherApp / toCurrentApp open an app:
            // hand the bar over when the app's own attributes arrive, so the launcher's bar
            // appearance never flashes in between.
            2, 7, 9, 13 -> {
                if (inRecents || launching) {
                    inRecents = false
                    launching = true
                    main.removeCallbacks(launchTimeout)
                    main.postDelayed(launchTimeout, LAUNCH_HANDOFF_MS)
                    "launch"
                } else "leave"
            }
            else -> {
                inRecents = false
                clearLaunch()
                "leave"
            }
        }
        DebugLog.d(TAG, "gesture state $state -> $decision")
        apply()
    }

    private fun onForeground(pkg: String) {
        if (launching) {
            // The app reports its bars ~20 ms after the tap while the card still has ~600 ms of
            // opening animation left: fade in alongside it, slow at first, so the bar grows in
            // with the app instead of popping over the card.
            clearLaunch()
            DebugLog.d(TAG, "launched app $pkg took the bar; follow opening")
            bars?.set(hidden = hidden, animate = true, follow = true)
            return
        }
        if (!inRecents || SystemClock.uptimeMillis() - enteredAt < ENTER_GRACE_MS) return
        inRecents = false
        DebugLog.d(TAG, "foreground bar attributes from $pkg; show")
        apply()
    }

    private fun clearLaunch() {
        launching = false
        main.removeCallbacks(launchTimeout)
    }

    private val hidden get() = enabled && (inRecents || launching)

    private fun apply() {
        bars?.set(hidden = hidden, animate = true)
    }

    fun refreshSettings(): Boolean = guarded("refresh") {
        HostAccess.onMain {
            if (!enabled) {
                inRecents = false
                clearLaunch()
            }
            bars?.set(hidden = hidden, animate = false)
        }
    }

    override fun onPrepareHotReload() {
        HostAccess.onMain {
            inRecents = false
            clearLaunch()
            val previous = bars
            bars = null
            previous?.set(hidden = false, animate = false)
        }
    }

    private inline fun guarded(action: String, block: () -> Unit): Boolean =
        runCatching(block).onFailure { DebugLog.w(TAG, "$action failed", it) }.isSuccess

    /** All access is on the SystemUI main looper. */
    private class StatusBars(private val windowType: Class<*>, private val viewType: Class<*>) {
        private val global = Class.forName("android.view.WindowManagerGlobal")
        private val getGlobal = HostAccess.requireDeclaredMethod(global, "getInstance", accessible = true)
        private val getViews = HostAccess.requireDeclaredMethod(global, "getWindowViews", accessible = true)
        private val animators = WeakHashMap<View, ObjectAnimator>()
        private var hidden = false
        private val followCurve = PathInterpolator(0.6f, 0f, 0.8f, 1f)

        fun set(hidden: Boolean, animate: Boolean, follow: Boolean = false) {
            val changed = hidden != this.hidden
            this.hidden = hidden
            val target = if (hidden) 0f else 1f
            views().forEach { view ->
                if (!changed && (view.transitionAlpha == target || animators[view]?.isRunning == true)) return@forEach
                animators.remove(view)?.cancel()
                if (hidden || !animate || !view.isAttachedToWindow) {
                    view.transitionAlpha = target
                } else {
                    animators[view] = ObjectAnimator.ofFloat(view, "transitionAlpha", target).apply {
                        duration = if (follow) FOLLOW_MS else SHOW_MS
                        if (follow) interpolator = followCurve
                        start()
                    }
                }
            }
        }

        private fun views(): List<View> {
            val roots = getViews.invoke(getGlobal.invoke(null)) as? List<*>
                ?: error("WindowManagerGlobal did not return a window list")
            val found = ArrayList<View>(2)
            roots.filterIsInstance<View>().filter(windowType::isInstance).forEach { collect(it, found) }
            return found
        }

        private fun collect(view: View, out: MutableList<View>) {
            if (viewType.isInstance(view)) { out += view; return }
            if (view is ViewGroup) for (i in 0 until view.childCount) collect(view.getChildAt(i), out)
        }
    }
}
