package com.takekazex.hypertweak.hook.rules.systemui.gesturebar

import com.takekazex.hypertweak.hook.base.cachedDeclaredMethod
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.app.ActivityManager
import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.SparseArray
import androidx.core.util.forEach
import android.view.View
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.rules.backgesture.AospBackSystemUiHooker
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import com.takekazex.hypertweak.hook.base.ResourceValueRouter
import com.takekazex.hypertweak.util.ignoreFailure
import io.github.libxposed.api.XposedInterface
import kotlin.math.roundToInt

/**
 * Hides the gesture bar (小白条) and keeps it hidden for exactly as long as recent tasks owns the
 * bottom of the screen.
 *
 * Four independent switches share this one draw path, which is why they live in one hooker:
 * - [PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR] hides it everywhere (the original feature);
 * - [PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR_RECENTS] hides it only in recent tasks;
 * - [PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR_LAUNCHER] hides it only over the launcher's Home surface;
 * - [SystemUiSettingsKeys.KEY_GESTURE_BAR_ATTACH_TRANSITION] keeps it attached to the application during
 *   the swipe-up transition, which is what makes hiding it there look native;
 * - [SystemUiSettingsKeys.KEY_GESTURE_BAR_AUTO_HIDE] fades it out after a few idle seconds over an
 *   application and back in when the bottom edge is touched ([GestureBarIdleController]).
 *
 * The desktop switch is decided by [LauncherHomePolicy] from the newest task of the primary
 * display. It is the only source that survives HYOS running Recents inside the same launcher
 * activity, and it is why the bar cannot simply follow "is the launcher foreground".
 *
 * State and decisions belong to [GestureBarState]. This class only feeds it host events, performs
 * the returned action on the real views, and owns the deadline timer. The previous implementation
 * had two overlapping state classes, a 700 ms reveal timer, a 1.2 s polling watchdog with a
 * four-round patience counter, and a separate alpha map; those are all gone.
 *
 * Suppression ends on evidence, in this order:
 * 1. the launcher/Shell Overview exit plus the finished return transition (normal path);
 * 2. the finished return transition alone, when the Overview source never reported;
 * 3. the display deadline, which fails open so a lost event cannot leave the bar hidden.
 */
object HideBottomBarHooker : StaticHooker() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingHideGestureBar by hookSetting(false) { Preferences.getBoolean(PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR, false) }
    private val settingGestureBarRaiseLayout by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_GESTURE_BAR_RAISE_LAYOUT, false)
    }
    private val settingHideGestureBarRecents by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR_RECENTS, false)
    }
    private val settingHideGestureBarLauncher by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR_LAUNCHER, false)
    }
    private val settingGestureBarAttachTransition by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_GESTURE_BAR_ATTACH_TRANSITION, false)
    }
    private val settingGestureBarAutoHide by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_GESTURE_BAR_AUTO_HIDE, false)
    }

    init {
        hostRecovery(HostRecoveryPhase.WINDOWS) {
            recoverExistingViews(it.views, it.component)
        }
    }

    private val navigationHandleClassNames = listOf(
        "com.android.systemui.navigationbar.gestural.NavigationHandle",
        "com.android.systemui.navigationbar.gestural.QuickswitchOrientedNavHandle"
    )

    private const val DECORATION_VIEW =
        "com.android.wm.shell.multitasking.miuimultiwinswitch.miuiwindowdecor.decoration.MiuiDecorationBottomView"

    private val hooksApplied = generationResource(AtomicBoolean(false)) { it.set(false) }
    private var hideGestureBarEnabled by generationState { false }
    private var raiseLayoutEnabled by generationState { false }
    private var hideInRecentsEnabled by generationState { false }
    private var hideInLauncherEnabled by generationState { false }
    private var attachTransitionEnabled by generationState { false }
    private var autoHideEnabled by generationState { false }
    private var followGenerationActive by generationState { false }

    private val state = GestureBarState()
    private val handleViews = instanceTracker()
    private val navigationBars = instanceTracker()
    private val presentation: GestureBarPresentation = GestureBarPresentation(state,
        views = { handleViews.snapshot().filterIsInstance<View>() },
        isHandle = ::isHandle, active = { followGenerationActive }, scheduleDeadline = { deadlines.scheduleDeadline(it) })

    private val followHandler by lazy { Handler(Looper.getMainLooper()) }
    private val deadlines: GestureBarDeadlines = GestureBarDeadlines(state, { followHandler }) { events.onDeadline(it) }

    private var hostContext by generationState { WeakReference<Context>(null) }

    private val home: GestureBarHomeProbe = GestureBarHomeProbe(
        context = { hostContext.get() }, handler = { followHandler },
        enabled = { hideInLauncherEnabled || autoHideEnabled }, active = { followGenerationActive },
        overviewOnScreen = { state.isOverviewOnScreen(PRIMARY_DISPLAY) || queryOverviewVisible(PRIMARY_DISPLAY) == true },
        repaint = ::repaintGestureBarViews)

    private val events: GestureBarEvents = GestureBarEvents(state, deadlines,
        active = { followGenerationActive }, queryOverviewVisible = ::queryOverviewVisible,
        applyCurrent = presentation::applyCurrentState, refreshHome = home::refreshLauncherHome,
        animate = presentation::animateHandles, hide = presentation::fadeImmediately)

    // Zeroes navigation_bar_height while the bar is hidden without the raised layout. Subscribed
    // only in that state, so the framework Resources reader is not hooked for anyone else.
    private var navBarHeightRule: AutoCloseable? by generationState { null }

    /** The bottom-edge observer; non-null exactly while idle auto-hide is armed. Main thread only. */
    private var touchObserver: GestureBarTouchObserver? by generationState { null }

    private val idle: GestureBarIdleController = GestureBarIdleController(
        scheduler = HandlerGestureBarScheduler { followHandler },
        fader = AnimatorFader(),
        requestEvidence = {
            SystemClock.uptimeMillis().also { home.refreshLauncherHome("idle") }
        },
        mayHide = { GestureBarIdlePolicy.mayHide(idleInputs(it)) },
        repaint = ::repaintPrimaryHandles,
        onDecision = { since, fade ->
            DebugLog.d(TAG, if (fade) "auto-hide fading out" else "auto-hide kept the bar ${idleInputs(since)}")
        }
    )

    /** Guards the idle alpha layer against a handle subclass whose onDraw re-enters the parent's. */
    private val idleLayerActive = ThreadLocal<Boolean>()

    /** Whether any feature of this hooker is on, so the draw hooks can skip work when idle. */
    private val anyEnabled: Boolean
        get() = hideGestureBarEnabled || hideInLauncherEnabled || autoHideEnabled ||
            (hideInRecentsEnabled && attachTransitionEnabled)

    // ── Lifecycle ────────────────────────────────────────────────────────────────

    override fun saveHotReloadState(): Any = arrayOf<Any>(
        ArrayList(handleViews.snapshot()),
        state.save(),
        ArrayList(navigationBars.snapshot()),
        synchronized(presentation.hostAlphas) {
            presentation.hostAlphas.map { (view, alpha) -> arrayOf<Any>(view, alpha) }.toTypedArray()
        },
        // The desktop answer survives the handoff so the replacement does not draw the bar for
        // a frame on a Home screen that already had it hidden. Older payloads simply lack it.
        home.launcherHomeVisible
    )

    override fun restoreHotReloadState(state: Any?) {
        val values = state as? Array<*> ?: return
        (values.getOrNull(0) as? List<*>)?.filterIsInstance<View>()?.forEach(handleViews::add)
        this.state.restore(values.getOrNull(1), SystemClock.uptimeMillis())
        (values.getOrNull(2) as? List<*>)?.filterNotNull()?.forEach(navigationBars::add)
        (values.getOrNull(3) as? Array<*>)?.forEach { row ->
            val pair = row as? Array<*> ?: return@forEach
            val view = pair.getOrNull(0) as? View ?: return@forEach
            val alpha = pair.getOrNull(1) as? Float ?: return@forEach
            presentation.hostAlphas[view] = alpha
        }
        // Only meaningful while the switch is on; refreshSettings() below re-reads it and drops
        // a restored answer that belongs to a switch the user has since turned off.
        home.launcherHomeVisible = values.getOrNull(4) as? Boolean ?: false
        refreshSettings()
    }

    /** Shared SystemUI recovery also backfills upgrades from versions with no saved hosts. */
    internal fun recoverExistingViews(views: List<View>, component: Any?) {
        views.filter(::isHandleOrDecoration).forEach(handleViews::add)
        recoverNavigationBars(component)
        refreshNavigationLayout()
        // The native Overview map survives module replacement, including an already-open Recents.
        if (component != null) runCatching {
            val controller = shellController(component) ?: return@runCatching
            val query = HostAccess.method(
                controller, "isOverviewVisible", Int::class.javaPrimitiveType!!
            ) ?: return@runCatching
            handleViews.snapshot().filterIsInstance<View>()
                .mapNotNull { it.display?.displayId }.distinct().forEach { displayId ->
                    if (query.invoke(controller, displayId) == true) {
                        state.onOverview(displayId, true, SystemClock.uptimeMillis())
                    }
                }
        }.onFailure { DebugLog.w(TAG, "failed to recover native overview state", it) }
        // A replacement generation starts with no desktop answer, and the switch may already be
        // on: re-read it before the first frame instead of waiting for the next task move.
        home.refreshLauncherHome("recovery")
        syncAutoHide("recovery")
        presentation.applyCurrentState()
        // The replacement's draw gate is a different callback instance; the frame recorded by the
        // retired generation was drawn under the old decision. Repaint so a switch that changed
        // while the module was being replaced is visible without waiting for a host invalidation.
        repaintGestureBarViews()
        DebugLog.i(TAG, "hot reload recovered hosts=${handleViews.snapshot().size} " +
            "suppressed=${state.suppressedDisplays()}")
    }

    override fun onPrepareHotReload() {
        deadlines.cancelAllDeadlines()
        // Only our handle alpha animation is owned here; the WM surface remains native.
        synchronized(presentation.hostAlphas) { presentation.hostAlphas.keys.toList() }.forEach { view ->
            HostAccess.onMain { view.animate().cancel() }
        }
        AospBackSystemUiHooker.setOverviewVisibilityListener(null)
        hooksApplied.set(false)
        // The retiring generation hands the bar back fully visible; the replacement re-arms and
        // starts a fresh idle countdown instead of inheriting a faded state.
        runCatching {
            HostAccess.onMain {
                touchObserver?.close()
                touchObserver = null
                idle.reset()
            }
        }.onFailure { DebugLog.w(TAG, "failed to retire gesture bar auto-hide", it) }

        home.retire()

        state.clear()
        presentation.hostAlphas.clear()
        presentation.fadingDisplays.clear()
        presentation.selfDrivenAlpha.clear()
        presentation.ownAlphaWrite.remove()

        handleViews.clear()
        navigationBars.clear()
        hostContext.clear()
    }

    // Host hooks attach from onPackageReady and the Resources rule only while hiding, so onHook
    // legitimately registers nothing itself.
    override val expectsHooks: Boolean get() = false

    override fun onHook() {
        followGenerationActive = true
        loadSettings()
        // Dynamic SystemUI classes are hooked from HookEntry.onPackageReady.
    }

    fun onPackageReady(context: Context?, readyClassLoader: ClassLoader) {
        // The context must be adopted even when the hooks are already installed: hot reload
        // re-enters here with a fresh generation, and losing the context silently disables every
        // platform query (the overview fallback then never recovers the bar).
        adoptContext(context)
        if (hooksApplied.getAndSet(true)) return
        loadSettings()
        applyDynamicHooks(readyClassLoader)
        // HYOS MiuiHome publishes its completed Dart Overview state through the authenticated
        // bridge rather than necessarily calling Shell's overview pair. Registration replays the
        // current state immediately, including upgrades from APKs that saved no state payload.
        AospBackSystemUiHooker.setOverviewVisibilityListener { visible ->
            // The bridge carries no display id; the primary display is the one it describes.
            if (visible == null) return@setOverviewVisibilityListener
            if (events.onOverview(PRIMARY_DISPLAY, visible)) {
                DebugLog.d(TAG, "launcher overview=$visible")
                wakeIdle()
            }
        }
        // Upgrades from versions that saved no feature state, and any start where the switch is
        // already on, need the desktop answer before the first frame can be decided.
        home.refreshLauncherHome("package ready")
        syncAutoHide("package ready")
    }

    // ── Launcher Home surface ────────────────────────────────────────────────────

    /**
     * Re-reads what currently owns the primary display.
     *
     * The answer changes only when a task moves, Recents opens or closes, or the keyguard appears,
     * so it is refreshed from those events and from a throttled check in the draw gate instead of
     * being queried per frame. A pending probe is never doubled, and the draw gate keeps using the
     * last answer until a new one arrives.
     */
    /** Adopts the SystemUI application context, keeping the last usable one across hot reload. */
    private fun adoptContext(context: Context?) {
        val usable = context?.applicationContext ?: context ?: return
        hostContext = WeakReference(usable)
        Preferences.initLocalCache(usable)
    }

    /** Applies a committed live-settings change from the shared dispatcher. */
    fun refreshSettings() {
        // Hot reload restores state without going through onPackageReady; recover the context here
        // too, otherwise the platform query stays unavailable for the whole generation.
        if (hostContext.get() == null) {
            adoptContext(runCatching { com.takekazex.hypertweak.hook.base.HostContext.appContextOrNull }
                .getOrNull())
        }
        val previousHide = hideGestureBarEnabled
        val previousRaise = raiseLayoutEnabled
        val previousRecents = hideInRecentsEnabled
        val previousLauncher = hideInLauncherEnabled
        val previousAttach = attachTransitionEnabled
        val previousAutoHide = autoHideEnabled
        loadSettings()
        // Idempotent, and also the hot-reload path: a restored generation loads the same switches
        // in onHook, so the comparison below would return before the observer was ever attached.
        syncAutoHide("settings")
        if (previousHide == hideGestureBarEnabled && previousRaise == raiseLayoutEnabled &&
            previousRecents == hideInRecentsEnabled && previousLauncher == hideInLauncherEnabled &&
            previousAttach == attachTransitionEnabled && previousAutoHide == autoHideEnabled
        ) return
        DebugLog.i(TAG, "live settings applied hide=$hideGestureBarEnabled raise=$raiseLayoutEnabled " +
            "recents=$hideInRecentsEnabled launcher=$hideInLauncherEnabled " +
            "attach=$attachTransitionEnabled autoHide=$autoHideEnabled")
        if (previousHide != hideGestureBarEnabled || previousRaise != raiseLayoutEnabled) {
            refreshNavigationLayout()
        }
        if (previousLauncher != hideInLauncherEnabled || previousAutoHide != autoHideEnabled) {
            // Turning the switch off must hand the display back immediately, and turning it back
            // on must re-read the surface instead of trusting an answer from another session. A
            // value restored across replacement is kept: the switch did not change here, and the
            // forced re-probe below corrects it without drawing the bar for a frame in between.
            if (!hideInLauncherEnabled && !autoHideEnabled) home.launcherHomeVisible = false
            home.launcherHomeProbedAt = 0L
            home.refreshLauncherHome("settings")
        }
        if (!anyEnabled) {
            // Turning the feature off must hand every display back immediately, including a
            // suppression carried over from the previous generation.
            deadlines.cancelAllDeadlines()
            val suppressed = state.suppressedDisplays()
            state.clear()
            presentation.restoreHandles(suppressed)
        } else {
            presentation.applyCurrentState()
        }
        // The draw gate only skips the *next* frame and nothing asks for one, so a committed
        // change repainted nothing: the pill already on screen stayed there after the switch was
        // turned on, and stayed missing after it was turned off, until some unrelated host
        // invalidation happened to arrive. That is the reported "only works after a restart".
        // Repaint after the alpha work above so the new gate and the restored alpha share a frame.
        repaintGestureBarViews()
    }

    private fun loadSettings() {
        hideGestureBarEnabled = settingHideGestureBar
        raiseLayoutEnabled = settingGestureBarRaiseLayout
        hideInRecentsEnabled = settingHideGestureBarRecents
        hideInLauncherEnabled = settingHideGestureBarLauncher
        attachTransitionEnabled = settingGestureBarAttachTransition
        autoHideEnabled = settingGestureBarAutoHide
        syncNavBarHeightRule()
    }

    private fun syncNavBarHeightRule() {
        if (generationRetired) return
        val wanted = hideGestureBarEnabled && !raiseLayoutEnabled
        val rule = navBarHeightRule
        if (wanted && rule == null) {
            // Hiding the gesture bar zeroes this framework inset dimension on purpose.
            navBarHeightRule = ResourceValueRouter.subscribe(this, ResourceValueRouter.Channel.DIMENSION_PIXEL_SIZE,
                setOf("navigation_bar_height"), setOf("android", "com.android.systemui")) { _, _, _ ->
                if (hideGestureBarEnabled && !raiseLayoutEnabled) 0 else null
            }
        } else if (!wanted && rule != null) {
            ignoreFailure(rule::close)
            navBarHeightRule = null
        }
    }

    // ── Idle auto-hide ───────────────────────────────────────────────────────────

    /**
     * Attaches the bottom-edge observer while auto-hide is wanted and detaches it otherwise.
     *
     * Without an observer the bar would have no way back, so a refused attachment leaves auto-hide
     * disarmed ([GestureBarIdlePolicy] requires the observer) rather than hiding blindly.
     */
    private fun syncAutoHide(reason: String) {
        if (generationRetired) return
        runCatching {
            HostAccess.onMain {
                if (!followGenerationActive) return@onMain
                val wanted = autoHideEnabled && !hideGestureBarEnabled
                val observer = touchObserver
                when {
                    wanted && observer == null -> {
                        val context = hostContext.get() ?: run {
                            DebugLog.d(TAG, "auto-hide waits for a host context ($reason)"); return@onMain
                        }
                        val attached = GestureBarTouchObserver.attach(
                            context, PRIMARY_DISPLAY, ::bottomZoneTop, idle::wake
                        ) ?: return@onMain
                        touchObserver = attached
                        DebugLog.i(TAG, "auto-hide armed ($reason)")
                        home.refreshLauncherHome("auto-hide")
                        idle.wake()
                    }
                    !wanted && observer != null -> {
                        touchObserver = null
                        observer.close()
                        idle.reset()
                        DebugLog.i(TAG, "auto-hide disarmed ($reason)")
                    }
                    !wanted -> idle.reset()
                }
            }
        }.onFailure { DebugLog.w(TAG, "failed to sync gesture bar auto-hide", it) }
    }

    /** Shows the bar and restarts the countdown after an event that may have changed the screen. */
    private fun wakeIdle() {
        if (!autoHideEnabled || !followGenerationActive) return
        followHandler.post {
            if (followGenerationActive && touchObserver != null) idle.wake()
        }
    }

    private fun idleInputs(evidenceSince: Long): GestureBarIdleInputs =
        GestureBarIdleInputs(
            enabled = autoHideEnabled && followGenerationActive,
            hideEverywhere = hideGestureBarEnabled,
            touchObserverAttached = touchObserver != null,
            evidenceFresh = home.topTaskAnswered && home.launcherHomeProbedAt >= evidenceSince,
            launcherHome = home.launcherHomeVisible,
            overviewOrSession = state.isOverviewOnScreen(PRIMARY_DISPLAY) ||
                state.isTracked(PRIMARY_DISPLAY),
            keyguardLocked = home.keyguardLocked
        )

    /**
     * Top edge, in display coordinates, of the touch zone that reveals the bar: the navigation bar
     * window, extended to [MIN_TOUCH_ZONE_DP] when the gestural window is thinner than a finger.
     * With no live handle there is no zone, and nothing hidden to reveal either.
     */
    private fun bottomZoneTop(): Float {
        val handle = liveGestureBarViews().firstOrNull {
            isHandle(it) && (it.display?.displayId ?: PRIMARY_DISPLAY) == PRIMARY_DISPLAY
        } ?: return Float.MAX_VALUE
        val root = handle.rootView
        val location = IntArray(2)
        root.getLocationOnScreen(location)
        val top = location[1].toFloat()
        val minZone = MIN_TOUCH_ZONE_DP * root.resources.displayMetrics.density
        return minOf(top, top + root.height - minZone)
    }

    /** Repaints the primary display's handles for one step of the idle fade. */
    private fun repaintPrimaryHandles() {
        liveGestureBarViews()
            .filter { isHandle(it) && (it.display?.displayId ?: PRIMARY_DISPLAY) == PRIMARY_DISPLAY }
            .forEach { view ->
                runCatching { view.invalidate() }
                    .onFailure { DebugLog.w(TAG, "failed to repaint the gesture bar", it) }
            }
    }

    // ── Evidence → state ─────────────────────────────────────────────────────────

    /** Null when the native visibility map cannot be reached; callers must not guess. */
    /**
     * The platform's own answer for "is Recents on screen", or null when it cannot be asked.
     *
     * Every failure path is logged at DEBUG: a silently null answer is indistinguishable from a
     * genuinely unavailable platform and made a cancelled swipe look like a stuck session.
     */
    private fun queryOverviewVisible(display: Int): Boolean? = runCatching {
        val context = hostContext.get() ?: run {
            DebugLog.d(TAG, "overview query unavailable: no host context"); return@runCatching null
        }
        val app = context.applicationContext ?: context
        val component = HostAccess.read(app, "mSysUIComponent")
            ?: HostAccess.read(app, "mInitializer")?.let {
                HostAccess.invoke(it, "getSysUIComponent")
            } ?: run {
            DebugLog.d(TAG, "overview query unavailable: no SysUIComponent"); return@runCatching null
        }
        val controller = shellController(component) ?: run {
            DebugLog.d(TAG, "overview query unavailable: no ShellController"); return@runCatching null
        }
        val query = HostAccess.method(
            controller, "isOverviewVisible", Int::class.javaPrimitiveType!!
        ) ?: run {
            DebugLog.d(TAG, "overview query unavailable: no isOverviewVisible"); return@runCatching null
        }
        query.invoke(controller, display) as? Boolean
    }.getOrElse {
        DebugLog.w(TAG, "failed to query native overview visibility", it)
        null
    }

    /**
     * Forces the next frame for every gesture-bar view the draw gate can affect.
     *
     * The gate lives in `onDraw`, and skipping a draw never schedules another one: the handle's
     * RenderNode keeps whatever it recorded last. A switch change therefore repainted nothing and
     * the bar stayed exactly as it was until some unrelated host invalidation happened to arrive -
     * which is the "the toggle only works after a SystemUI restart" report. `invalidate()` re-runs
     * the gate immediately, so hiding and revealing both apply in the next frame.
     */
    private fun repaintGestureBarViews() {
        HostAccess.onMain {
            if (!followGenerationActive) return@onMain
            // The install-time log shows handles=0 because no handle has drawn yet; a toggle in
            // that state would otherwise repaint nothing at all. Discover the live hosts, but only
            // when the tracker has no attached one - the window walk is not worth repeating once
            // the draw hook has populated it.
            var views = liveGestureBarViews()
            if (views.isEmpty()) {
                discoverHandleViews()
                views = liveGestureBarViews()
            }
            views.forEach { view ->
                runCatching { view.invalidate() }
                    .onFailure { DebugLog.w(TAG, "failed to repaint the gesture bar", it) }
            }
        }
    }

    /** The tracked handles and decoration views that are currently attached to a window. */
    private fun liveGestureBarViews(): List<View> = handleViews.snapshot().filterIsInstance<View>()
        .filter(::isHandleOrDecoration)
        .filter { it.isAttachedToWindow }

    /** Adopts the handles that exist right now, for a toggle that arrives before any draw. */
    private fun discoverHandleViews() {
        runCatching {
            android.view.inspector.WindowInspector.getGlobalWindowViews().forEach { root ->
                collectHandleViews(root, 0)
            }
        }.onFailure { DebugLog.w(TAG, "failed to discover gesture bar hosts", it) }
    }

    private fun collectHandleViews(view: View, depth: Int) {
        // Window trees are shallow; the bound keeps a pathological hierarchy from stalling main.
        if (depth > MAX_VIEW_DEPTH) return
        if (isHandleOrDecoration(view)) handleViews.add(view)
        if (view is android.view.ViewGroup) {
            for (index in 0 until view.childCount) {
                collectHandleViews(view.getChildAt(index) ?: continue, depth + 1)
            }
        }
    }

    // ── Deadline timer ───────────────────────────────────────────────────────────

    // ── View effects ─────────────────────────────────────────────────────────────

    private fun isHandle(view: View): Boolean =
        generateSequence(view.javaClass as Class<*>?) { it.superclass }
            .any { it.name in navigationHandleClassNames }

    private fun isHandleOrDecoration(view: View): Boolean =
        isHandle(view) || generateSequence(view.javaClass as Class<*>?) { it.superclass }
            .any { it.name == DECORATION_VIEW }

    // ── Navigation bar layout ────────────────────────────────────────────────────

    private fun shellController(component: Any): Any? {
        val shell = HostAccess.read(component, "setShell") ?: return null
        return HostAccess.read(shell, "this\$0")
    }

    private fun recoverNavigationBars(component: Any?) {
        if (component == null) return
        runCatching {
            val controller = HostAccess.provider(component, "navigationBarControllerImplProvider")
                ?: error("Missing native navigation bar controller")
            val bars = HostAccess.read(controller, "mNavigationBars") as? SparseArray<*>
                ?: error("Missing native navigation bar map")
            bars.forEach { _, bar -> bar?.let(navigationBars::add) }
        }.onFailure { DebugLog.w(TAG, "failed to recover navigation layouts", it) }
    }

    /** Rebuild native insets for all rotations; invalidation alone only changes the drawn pill. */
    private fun refreshNavigationLayout() {
        HostAccess.onMain {
            val app = hostContext.get()?.let { it.applicationContext ?: it }
            if (app != null) {
                val component = HostAccess.read(app, "mSysUIComponent")
                    ?: HostAccess.read(app, "mInitializer")?.let {
                        HostAccess.invoke(it, "getSysUIComponent")
                    }
                recoverNavigationBars(component)
            }
            navigationBars.snapshot().forEach { bar ->
                runCatching {
                    val view = HostAccess.read(bar, "mView") as? View ?: return@runCatching
                    if (!view.isAttachedToWindow) return@runCatching
                    val update = HostAccess.method(bar, "updateViewLayout", Int::class.javaPrimitiveType!!)
                        ?: error("Missing native navigation layout update")
                    update.invoke(bar, view.display?.rotation ?: return@runCatching)
                    view.requestLayout()
                    view.requestApplyInsets()
                }.onFailure { DebugLog.w(TAG, "failed to refresh native navigation insets", it) }
            }
        }
    }

    // ── Hook installation ────────────────────────────────────────────────────────

    private fun applyDynamicHooks(cl: ClassLoader) {
        // Capture newly created controllers; recovery adopts controllers from older APKs.
        runCatching {
            cl.loadClass("com.android.systemui.navigationbar.views.NavigationBar")
                .cachedDeclaredMethod("updateViewLayout", Int::class.javaPrimitiveType, accessible = false).hook {
                    before { param -> navigationBars.add(param.thisObject) }
                }
        }.onFailure { DebugLog.hookFailed(TAG, "NavigationBar#updateViewLayout(int)", it) }

        hookOverviewVisibility(cl)
        hookHandleAlpha(cl)
        hookAttachmentSampling(cl)
        hookTransitionFinished(cl)
        hookLauncherHomeSurface(cl)
        navigationHandleClassNames.forEach { hookOnDraw(cl, it) }
        hookDecorationView(cl)
        hookAuthContainer(cl)
        // One line per installation: the resolved targets and the live switches. Without it a
        // silently skipped hook only shows up as "the feature does nothing".
        DebugLog.i(TAG, "dynamic hooks installed " +
            "handles=${handleViews.snapshot().size} hide=$hideGestureBarEnabled " +
            "recents=$hideInRecentsEnabled launcher=$hideInLauncherEnabled " +
            "attach=$attachTransitionEnabled autoHide=$autoHideEnabled")
    }

    /**
     * Re-reads the launcher Home surface when the platform says the bottom of the screen may have
     * changed owner.
     *
     * SystemUI already owns the task-stack client that produces these callbacks, so they arrive on
     * the main thread and cost nothing while the switch is off. They are preferred over a timer
     * because each one is a real transition: another task to the front, a display change, or the
     * keyguard appearing over the desktop.
     */
    private fun hookLauncherHomeSurface(cl: ClassLoader) {
        val targets = listOf(
            "com.android.systemui.shared.system.TaskStackChangeListeners\$Impl" to listOf(
                "onTaskMovedToFront" to arrayOf<Class<*>>(ActivityManager.RunningTaskInfo::class.java),
                "onTaskStackChanged" to arrayOf<Class<*>>(),
                "onTaskDisplayChanged" to arrayOf<Class<*>>(
                    Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!
                )
            ),
            // The keyguard covers the desktop without moving any task, so it needs its own event.
            "com.android.systemui.statusbar.policy.KeyguardStateControllerImpl" to listOf(
                "notifyKeyguardState" to arrayOf<Class<*>>(
                    Boolean::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!
                )
            )
        )
        targets.forEach { (className, methods) ->
            runCatching {
                val type = cl.loadClass(className)
                methods.forEach { (name, parameters) ->
                    runCatching {
                        HostAccess.requireDeclaredMethod(type, name, *parameters, accessible = false).hook {
                            after {
                                home.refreshLauncherHome("$className.$name")
                                // A new task in front (an app opening, returning, rotating to
                                // another display) or the keyguard: show the bar and recount.
                                if (name != "onTaskStackChanged") wakeIdle()
                            }
                        }
                    }.onFailure { DebugLog.hookSkipped(TAG, "$className#$name", "${it.message}") }
                }
            }.onFailure { DebugLog.hookFailed(TAG, className, it) }
        }
    }

    /**
     * Records the host's own alpha requests so a reveal restores them, and keeps the handle dark
     * while a suppression is active.
     */
    private fun hookHandleAlpha(cl: ClassLoader) {
        runCatching {
            val handleClass = cl.loadClass(navigationHandleClassNames.first())
            val setAlpha = HostAccess.requireDeclaredMethod(handleClass, "setAlpha", Float::class.javaPrimitiveType, accessible = false)
            // Undo AOT inlining in the animator that also writes the alpha.
            deoptimize(setAlpha)
            deoptimize(HostAccess.requireDeclaredMethod(handleClass, "onAttachedToWindow", accessible = false))
            deoptimizeHandleAlphaCallers(setAlpha, cl)
            setAlpha.hook {
                before { param ->
                    if (!followGenerationActive || presentation.ownAlphaWrite.get() == true) return@before
                    val view = param.thisObject as? View ?: return@before
                    val alpha = param.args[0] as? Float ?: return@before
                    // Our own animation's intermediate values are not the host's alpha.
                    if (view in presentation.selfDrivenAlpha) return@before
                    if (presentation.hostAlphas.containsKey(view)) {
                        // Remember what the host wanted, but never let it brighten a hidden bar.
                        presentation.hostAlphas[view] = alpha
                        val displayId = view.display?.displayId ?: PRIMARY_DISPLAY
                        if (state.isSuppressed(displayId)) param.args[0] = minOf(view.alpha, alpha)
                    }
                }
            }
        }.onFailure { DebugLog.hookFailed(TAG, "NavigationHandle native alpha preservation", it) }
    }

    /**
     * The press animator writes the handle alpha from an anonymous listener whose class index R8
     * renumbers or merges between builds (`$2` became a merged `$1` on some OS4.0.4 builds), so
     * its compiled callers are resolved from the DEX call graph instead of a class name. This only
     * undoes inlining: a missing or empty result leaves the [hookHandleAlpha] hook in place.
     */
    private fun deoptimizeHandleAlphaCallers(setAlpha: java.lang.reflect.Method, cl: ClassLoader) {
        val apk = hookParam.appInfo?.sourceDir ?: return
        runCatching {
            prepareDexContract("systemui.navigation_handle_alpha_callers", apk, compute = { bridge ->
                val data = bridge.getMethodData(setAlpha) ?: return@prepareDexContract null
                HandleAlphaCallers(com.takekazex.hypertweak.hook.rules.shared.InliningCallers.of(data, cl))
            }, encode = { com.takekazex.hypertweak.hook.base.dex.DexContractMembers.encode("callers" to it.callers) },
                decode = { HandleAlphaCallers(it.executables("callers")) },
                install = { target ->
                    target.callers.forEach(::deoptimize)
                    DebugLog.d(TAG, "NavigationHandle alpha callers deoptimized count=${target.callers.size}")
                })
        }.onFailure { DebugLog.w(TAG, "NavigationHandle alpha caller deoptimization unavailable", it) }
    }

    private class HandleAlphaCallers(val callers: List<java.lang.reflect.Executable>)

    /** Observe the paired native attachment notifications; never alter surface ownership. */
    private fun hookAttachmentSampling(cl: ClassLoader) {
        runCatching {
            val method = cl.loadClass("com.android.systemui.navigationbar.NavigationBarControllerImpl\$1")
                .cachedDeclaredMethod("setNavigationBarLumaSamplingEnabled",
                    Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, accessible = false)
            // Deoptimize is best-effort; a failure there must never stop the hook from installing.
            deoptimize(method)
            runCatching {
                deoptimize(cl.loadClass("com.android.systemui.statusbar.CommandQueue\$H")
                    .cachedDeclaredMethod("handleMessage", android.os.Message::class.java, accessible = false))
            }.onFailure { DebugLog.w(TAG, "failed to deoptimize CommandQueue handler", it) }
            method.hook {
                after { param ->
                    val display = param.args[0] as? Int ?: return@after
                    val enabled = param.args[1] as? Boolean ?: return@after
                    // enabled=false: the gesture started and the token moved to the leaving
                    // application. enabled=true: that transition ended and the token is back at
                    // display level, which is when the bar may fade out.
                    runCatching { events.onAttachment(display, !enabled) }
                        .onFailure { DebugLog.w(TAG, "failed to apply attachment sampling", it) }
                }
            }
        }.onFailure { DebugLog.hookFailed(TAG, "native navigation attachment notification", it) }
    }

    /**
     * The platform restores the token at display level before the transition ends; this callback
     * arrives after the returning application is in place, so it is the precise reveal moment.
     */
    private fun hookTransitionFinished(cl: ClassLoader) {
        runCatching {
            cl.loadClass("com.android.systemui.statusbar.phone.CentralSurfacesCommandQueueCallbacks")
                .cachedDeclaredMethod("appTransitionFinished", Int::class.javaPrimitiveType, accessible = false).hook {
                    after { param ->
                        val display = param.args[0] as? Int ?: return@after
                        runCatching { events.onTransitionFinished(display) }
                            .onFailure { DebugLog.w(TAG, "failed to restore the gesture bar", it) }
                        if (display == PRIMARY_DISPLAY) wakeIdle()
                    }
                }
        }.onFailure { DebugLog.hookFailed(TAG, "appTransitionFinished(int)", it) }
    }

    /** Observe the paired native Overview notifications. */
    private fun hookOverviewVisibility(cl: ClassLoader) {
        val target = "com.android.wm.shell.sysui.ShellController"
        try {
            val controller = cl.loadClass(target)
            val methods = listOf("onOverviewShown" to true, "onOverviewHidden" to false).map { (name, visible) ->
                HostAccess.requireDeclaredMethod(controller, name, Int::class.javaPrimitiveType, accessible = false).also {
                    check(it.returnType == Void.TYPE)
                } to visible
            }
            // Resolve both halves before installing: a missing exit must never leave the bar hidden.
            methods.forEach { (method, visible) ->
                deoptimize(method)
                method.hook {
                    after { param ->
                        val displayId = param.args.firstOrNull() as? Int ?: return@after
                        runCatching { events.onOverview(displayId, visible) }
                            .onFailure { DebugLog.w(TAG, "failed to apply overview visibility", it) }
                        if (displayId == PRIMARY_DISPLAY) wakeIdle()
                    }
                }
            }
        } catch (t: Throwable) {
            DebugLog.hookFailed(TAG, "$target#onOverviewShown/Hidden(int)", t)
            return
        }
        // A launcher crash or rebind must not retain its last visible-Overview report.
        try {
            cl.loadClass("com.android.systemui.LauncherProxyService")
                .cachedDeclaredMethod("disconnectFromLauncherService", String::class.java, accessible = false).hook {
                    after {
                        deadlines.cancelAllDeadlines()
                        state.clear()
                        AospBackSystemUiHooker.clearLauncherOverviewVisibility()
                        presentation.restoreHandles(state.suppressedDisplays())
                        presentation.applyCurrentState()
                    }
                }
        } catch (t: Throwable) {
            DebugLog.hookFailed(TAG, "LauncherProxyService#disconnectFromLauncherService(String)", t)
        }
    }

    private fun hookOnDraw(cl: ClassLoader, className: String) {
        val target = "${className.substringAfterLast('.')}#onDraw(Canvas)"
        val targetClass = try {
            cl.loadClass(className)
        } catch (_: ClassNotFoundException) {
            DebugLog.hookSkipped(TAG, target, "class not found")
            return
        } catch (t: Throwable) {
            DebugLog.hookFailed(TAG, target, t)
            return
        }
        try {
            val methods = targetClass.declaredMethods.filter {
                it.name == "onDraw" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == Canvas::class.java
            }
            if (methods.isEmpty()) {
                DebugLog.hookSkipped(TAG, target, "method not found")
                return
            }
            methods.forEach { method ->
                method.hook {
                    before { param ->
                        val view = param.thisObject as? View ?: return@before
                        handleViews.add(view)
                        // Hide-everywhere wins immediately. Otherwise the bar keeps travelling with
                        // the app and is only suppressed once the leaving transition finished - and
                        // even then it must keep drawing while its own fade-out animation runs.
                        val display = view.display?.displayId ?: PRIMARY_DISPLAY
                        if (hideGestureBarEnabled || launcherHomeSuppresses(display) ||
                            (state.isSuppressed(display) && display !in presentation.fadingDisplays)
                        ) {
                            param.result = null
                        }
                    }
                    // Runs only when the gate above let the frame through.
                    intercept { chain -> drawWithIdleAlpha(chain) }
                }
            }
        } catch (t: Throwable) {
            DebugLog.hookFailed(TAG, target, t)
        }
    }

    /**
     * Draws the handle through the idle auto-hide multiplier: skipped while fully hidden, through a
     * view-sized alpha layer while fading, untouched otherwise.
     */
    private fun drawWithIdleAlpha(chain: XposedInterface.Chain): Any? {
        val alpha = idle.drawAlpha
        if (alpha >= 1f || idleLayerActive.get() == true) return chain.proceed()
        val view = chain.thisObject as? View ?: return chain.proceed()
        val canvas = chain.getArg(0) as? Canvas ?: return chain.proceed()
        if ((view.display?.displayId ?: PRIMARY_DISPLAY) != PRIMARY_DISPLAY) return chain.proceed()
        if (!autoHideEnabled) return chain.proceed()
        // The screen may have changed owner without a wake event (an app finishing itself).
        idle.revealIfNoLongerAllowed()
        if (alpha <= 0f) return null
        val saved = canvas.saveLayerAlpha(0f, 0f, view.width.toFloat(), view.height.toFloat(),
            (alpha * 255f).roundToInt().coerceIn(0, 255))
        idleLayerActive.set(true)
        try {
            return chain.proceed()
        } finally {
            idleLayerActive.remove()
            canvas.restoreToCount(saved)
        }
    }

    /**
     * Whether the desktop switch hides the bar on this display right now.
     *
     * Only the primary display has a launcher Home surface. The draw gate also throttles its own
     * platform query here: draws are far more frequent than the top task changes, and the answer is
     * only re-read after [LAUNCHER_HOME_STALE_MS] or when a host event already invalidated it.
     */
    private fun launcherHomeSuppresses(display: Int): Boolean {
        if (!hideInLauncherEnabled || display != PRIMARY_DISPLAY) return false
        val now = SystemClock.uptimeMillis()
        if (home.launcherHomeProbedAt == 0L || now - home.launcherHomeProbedAt >= LAUNCHER_HOME_STALE_MS) {
            home.refreshLauncherHome("draw")
        }
        return home.launcherHomeVisible
    }

    private fun hookDecorationView(cl: ClassLoader) {
        try {
            val decoration = cl.loadClass(DECORATION_VIEW)
            val onDrawMethods = decoration.declaredMethods.filter {
                it.name == "onDraw" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == Canvas::class.java
            }
            if (onDrawMethods.isEmpty()) {
                DebugLog.hookSkipped(TAG, "MiuiDecorationBottomView#onDraw(Canvas)", "method not found")
            }
            onDrawMethods.forEach { method ->
                method.hook {
                    before { param ->
                        (param.thisObject as? View)?.let(handleViews::add)
                        if (hideGestureBarEnabled) param.result = null
                    }
                }
            }
        } catch (t: Throwable) {
            DebugLog.hookFailed(TAG, "MiuiDecorationBottomView#onDraw(Canvas)", t)
        }
    }

    private fun hookAuthContainer(cl: ClassLoader) {
        try {
            val methods = cl.loadClass("com.android.systemui.biometrics.AuthContainerView")
                .declaredMethods.filter { it.name == "getmBottomHeight" && it.parameterTypes.isEmpty() }
            if (methods.isEmpty()) {
                DebugLog.hookSkipped(TAG, "AuthContainerView#getmBottomHeight()", "method not found")
            }
            methods.forEach { method ->
                method.hook {
                    after { param ->
                        if (hideGestureBarEnabled && !raiseLayoutEnabled) param.result = 0
                    }
                }
            }
        } catch (t: Throwable) {
            DebugLog.hookFailed(TAG, "AuthContainerView#getmBottomHeight()", t)
        }
    }

    private const val TAG = "HideBottomBar"
    private const val PRIMARY_DISPLAY = 0

    /** Smallest finger-sized band at the bottom edge that reveals an auto-hidden bar. */
    private const val MIN_TOUCH_ZONE_DP = 32f

    /** Depth bound for the one-off handle discovery; SystemUI window trees are far shallower. */
    private const val MAX_VIEW_DEPTH = 40

    /**
     * How long a launcher-Home answer stays usable before the draw gate asks again. The answer
     * changes on task moves, which the module observes directly; this only bounds how long a missed
     * event can keep a stale decision.
     */
    private const val LAUNCHER_HOME_STALE_MS = 700L

    /** The probe only needs the newest few tasks; the launcher Home task is always at the top. */
}
