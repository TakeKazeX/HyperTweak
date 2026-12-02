package com.takekazex.hypertweak.hook.rules.systemui.notification

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.cachedDeclaredField
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import android.app.PendingIntent
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Unlock the native whitelist, retaining PendingIntent, window-state and keyguard gates, and
 * optionally hide the banner's mini-window handle (and the height it reserves) while keeping
 * the pull-down gesture. Long-pressed (modal) shade rows keep their handle.
 */
object NotificationMiniWindowHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingNotificationMiniWindow || settingHideHeadsUpBar

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingNotificationMiniWindow by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_MINI_WINDOW, false)
    }
    private val settingHideHeadsUpBar by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADS_UP_MINI_BAR_HIDDEN, false)
    }

    init {
        hostRecovery(HostRecoveryPhase.WINDOWS) {
            recoverExistingViews(it.views)
        }
    }

    private const val TAG = "NotificationMiniWindow"
    private const val ROW = "com.android.systemui.statusbar.notification.row.ExpandableNotificationRowInjector"
    private const val MANAGER = "com.android.systemui.statusbar.notification.policy.AppMiniWindowManagerImpl"
    private val managers = instanceTracker()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var settingsField: Field? by generationState { null }
    private var whitelistFields by generationState { emptyList<Field>() }
    private var injectorField: Field? by generationState { null }
    private var updateBar: Method? by generationState { null }
    private var updateTip: Method? by generationState { null }
    private var enabled by generationState { false }
    private var hideHeadsUpBar by generationState { false }
    private var barContract: HeadsUpBarContract? by generationState { null }
    // Main-thread only: set for the duration of one suppressed updateMiniWindowBar() call.
    private var suppressGateOn: Thread? = null
    private var suppressedSlide: Boolean? = null
    @Volatile
    private var retired = false
    init { generationCleanup { retired = true } }

    override fun onHook() {
        if (!isMainProcess) return
        retired = false
        boundary("resolve") {
            val manager = MANAGER.toClassOrNull() ?: error("Missing mini-window manager")
            val row = ROW.toClassOrNull() ?: error("Missing notification row injector")
            val settings = "com.miui.systemui.notification.NotificationSettingsManager".toClassOrNull()
                ?: error("Missing notification settings")
            val gate = HostAccess.requireDeclaredMethod(manager, "canNotificationSlide", String::class.java, PendingIntent::class.java, accessible = false)
            check(gate.returnType == Boolean::class.javaPrimitiveType)
            settingsField = HostAccess.requireDeclaredField(manager, "notificationSettingsManager", accessible = true).apply {
                check(type == settings); isAccessible = true
            }
            whitelistFields = listOf("mAllowNotificationSlide", "mAllowNotificationSlideLocal").map { name ->
                HostAccess.requireDeclaredField(settings, name, accessible = true).apply { check(type == List::class.java); isAccessible = true }
            }
            injectorField = "com.android.systemui.statusbar.notification.row.ExpandableView".toClassOrNull()
                ?.cachedDeclaredField("mInjector", accessible = true)
                ?: error("Missing native row injector field")
            updateBar = HostAccess.requireDeclaredMethod(row, "updateMiniWindowBar", accessible = true)
            updateTip = HostAccess.requireDeclaredMethod(row, "updateFreeformTipView", accessible = true)
            enabled = settingNotificationMiniWindow
            // Both verified callers write canSlide, then use native bar/touch handling. Avoid
            // already-inlined gate bodies after attaching to a living SystemUI process.
            deoptimize(updateBar!!)
            deoptimize(updateTip!!)
            hideHeadsUpBar = settingHideHeadsUpBar
            gate.hook {
                before { param -> boundary("whitelist") {
                    if (!retired && enabled) {
                        val settingsInstance = settingsField?.get(param.thisObject) ?: return@boundary
                        managers.add(settingsInstance)
                        wrap(settingsInstance)
                    }
                } }
                after { param -> boundary("heads-up bar gate") {
                    if (suppressGateOn === Thread.currentThread() && suppressedSlide == null && !param.hasThrowable) {
                        // Only this call's bar expression sees false; canSlide is written back.
                        suppressedSlide = param.result as? Boolean ?: return@boundary
                        param.result = false
                    }
                } }
            }
            DebugLog.i(TAG, "HOOK_OK native notification slide whitelist; bar and gesture remain host-owned")
        }
        boundary("resolve heads-up bar") {
            val bar = updateBar ?: return@boundary
            val contract = HeadsUpBarContract.resolve(bar.declaringClass)
            barContract = contract
            bar.hook {
                intercept { chain -> interceptBar(chain, contract) }
            }
            DebugLog.i(TAG, "HOOK_OK heads-up mini-window bar visibility; pull-down stays native")
        }
    }

    private fun interceptBar(chain: XposedInterface.Chain, contract: HeadsUpBarContract): Any? {
        val suppress = !retired && hideHeadsUpBar && HookFailurePolicy.open(TAG, "heads-up bar state", false) {
            contract.isHeadsUpOutsideModal(chain.thisObject ?: return@open false)
        }
        if (!suppress) return chain.proceed()
        val previousOwner = suppressGateOn
        val previousSlide = suppressedSlide
        suppressGateOn = Thread.currentThread()
        suppressedSlide = null
        try {
            return chain.proceed()
        } finally {
            val real = suppressedSlide
            suppressGateOn = previousOwner
            suppressedSlide = previousSlide
            if (real != null) boundary("restore canSlide") {
                contract.canSlide.setBoolean(chain.thisObject, real)
                DebugLog.d(TAG, "heads-up handle hidden; canSlide restored=$real")
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun wrap(settings: Any) {
        whitelistFields.forEach { field ->
            val source = field.get(settings) as? List<String> ?: return@forEach
            if (source !is NotificationSlideWhitelist) {
                field.set(settings, NotificationSlideWhitelist(source) { enabled && !retired })
            }
        }
    }

    fun refreshSettings() {
        Preferences.invalidateRuntimeReadCache()
        enabled = settingNotificationMiniWindow
        hideHeadsUpBar = settingHideHeadsUpBar
        main.post {
            if (!retired) boundary("refresh existing rows") {
                val views = ArrayList<View>()
                fun collect(view: View) {
                    views += view
                    if (view is ViewGroup) for (index in 0 until view.childCount) collect(view.getChildAt(index))
                }
                WindowInspector.getGlobalWindowViews().forEach(::collect)
                recoverExistingViews(views)
            }
        }
    }

    fun recoverExistingViews(views: List<View>) {
        val field = injectorField ?: return
        val bar = updateBar ?: return
        val tip = updateTip ?: return
        views.filter { field.declaringClass.isInstance(it) }.forEach { view ->
            boundary("repaint native bar") {
                val injector = field.get(view) ?: return@boundary
                if (bar.declaringClass.isInstance(injector)) {
                    bar.invoke(injector)
                    tip.invoke(injector)
                }
            }
        }
    }

    override fun onPrepareHotReload() {
        retired = true
        // The successor replays rows after attaching; a retired generation never suppresses.
        main.removeCallbacksAndMessages(null)
        // Never leave a retired module's List/callback in the host, and never overwrite newer
        // cloud data that replaced our wrapper. Replacement recovery enrolls existing rows.
        managers.snapshot().forEach { settings -> boundary("restore whitelist") {
            whitelistFields.forEach { field ->
                val current = field.get(settings)
                if (current is NotificationSlideWhitelist) field.set(settings, current.source)
            }
        } }
    }

    private inline fun boundary(action: String, crossinline block: () -> Unit) =
        HookFailurePolicy.open(TAG, action, Unit) { block() }
}

/**
 * Native `updateMiniWindowBar()` shows the handle when
 * `canSlide && (pinned || isInModal || headsUpDisappearRunning) && state == SHADE`.
 * On regular screens modal entry requires an unpinned, non-heads-up row; tiny (flip cover)
 * screens skip that check, so the explicit isInModal test is what keeps the long-press handle.
 */
private class HeadsUpBarContract(
    private val view: Field,
    private val isInModal: Field,
    val canSlide: Field,
    private val pinnedStatus: Field,
    private val isPinned: Method,
    private val disappearRunning: Field,
) {
    fun isHeadsUpOutsideModal(injector: Any): Boolean {
        if (isInModal.getBoolean(injector)) return false
        val row = view.get(injector) ?: return false
        if (!pinnedStatus.declaringClass.isInstance(row)) return false
        val status = pinnedStatus.get(row)
        return (status != null && isPinned.invoke(status) == true) || disappearRunning.getBoolean(row)
    }

    companion object {
        private const val ROW = "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow"

        fun resolve(injectorClass: Class<*>): HeadsUpBarContract {
            val loader = injectorClass.classLoader
            val row = Class.forName(ROW, false, loader)
            fun boolField(owner: Class<*>, name: String) = HostAccess.requireDeclaredField(owner, name, accessible = true).apply {
                check(type == Boolean::class.javaPrimitiveType && !Modifier.isStatic(modifiers)) { "Unexpected $name" }
                isAccessible = true
            }
            val view = generateSequence<Class<*>>(injectorClass.superclass) { it.superclass }
                .firstNotNullOfOrNull { owner -> owner.declaredFields.singleOrNull { it.name == "view" } }
                ?: error("Missing injector view field")
            check(view.type.isAssignableFrom(row)) { "Injector view is not a notification row" }
            view.isAccessible = true
            val pinned = HostAccess.requireDeclaredField(row, "mPinnedStatus", accessible = true).apply { isAccessible = true }
            check(pinned.type.isEnum) { "PinnedStatus is not an enum" }
            val isPinned = HostAccess.requireDeclaredMethod(pinned.type, "isPinned", accessible = true)
            check(isPinned.returnType == Boolean::class.javaPrimitiveType)
            // At least one constant must read as unpinned, or "pinned" carries no signal.
            check(pinned.type.enumConstants.orEmpty().any { isPinned.invoke(it) == false })
            return HeadsUpBarContract(
                view = view,
                isInModal = boolField(injectorClass, "isInModal"),
                canSlide = boolField(injectorClass, "canSlide"),
                pinnedStatus = pinned,
                isPinned = isPinned,
                disappearRunning = boolField(row, "mHeadsupDisappearRunning"),
            )
        }
    }
}
