package com.takekazex.hypertweak.hook.rules.systemui.notification

import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.settings.contract.NotificationHeaderModel
import com.takekazex.hypertweak.settings.contract.NotificationHeaderMotionModel

import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.TextView
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostContext
import com.takekazex.hypertweak.hook.base.ViewVisibilityRouter
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.IdentityHashMap
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import androidx.core.view.isVisible

/**
 * Customizes only OS4's new-control-center notification header
 * (`MiuiNotificationHeaderView`). The classic QS header, control-center header, status bar, and
 * lockscreen reuse some resource ids, so every target is first captured from this exact parent.
 */
object NotificationHeaderHooker : StaticHooker() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingNotificationHeaderHideCarrier by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADER_HIDE_CARRIER, false)
    }
    private val settingNotificationHeaderHideTime by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADER_HIDE_TIME, false)
    }
    private val settingNotificationHeaderHideDate by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADER_HIDE_DATE, false)
    }
    private val settingNotificationHeaderDateAboveTime by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADER_DATE_ABOVE_TIME, false)
    }
    private val settingNotificationHeaderDateAlignment by hookSetting(NotificationHeaderModel.ALIGN_START) {
        Preferences.getInt(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADER_DATE_ALIGNMENT, NotificationHeaderModel.ALIGN_START)
    }
    private val settingNotificationHeaderTimeAlignment by hookSetting(NotificationHeaderModel.ALIGN_START) {
        Preferences.getInt(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADER_TIME_ALIGNMENT, NotificationHeaderModel.ALIGN_START)
    }
    private val settingGetNotificationHeaderTimeScale by hookSetting(1f) { Preferences.getFloat(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADER_TIME_SCALE, 1f) }

    override val installPolicy = InstallPolicy.WHEN_ENABLED

    override fun isFeatureEnabled(): Boolean =
        settingNotificationHeaderHideCarrier ||
            settingNotificationHeaderHideTime ||
            settingNotificationHeaderHideDate ||
            settingNotificationHeaderDateAboveTime ||
            NotificationHeaderModel.normalizeAlignment(settingNotificationHeaderDateAlignment) != NotificationHeaderModel.ALIGN_START ||
            NotificationHeaderModel.normalizeAlignment(settingNotificationHeaderTimeAlignment) != NotificationHeaderModel.ALIGN_START ||
            NotificationHeaderModel.normalizeTimeScale(settingGetNotificationHeaderTimeScale) != NotificationHeaderModel.DEFAULT_TIME_SCALE

    init {
        hostRecovery(HostRecoveryPhase.HEADERS) {
            it.headers = recoverExistingHosts(it.component, it.views)
        }
    }

    override fun recoverHotReloadHosts() {
        val app = hookParam.appContext ?: HostContext.appContextOrNull ?: return
        val component = HostAccess.read(app, "mSysUIComponent")
            ?: HostAccess.read(app, "mInitializer")?.let { HostAccess.invoke(it, "getSysUIComponent") }
        HostAccess.onMain {
            val views = mutableListOf<View>()
            fun collect(view: View) {
                views += view
                if (view is ViewGroup) {
                    for (index in 0 until view.childCount) collect(view.getChildAt(index))
                }
            }
            guarded("window views recovery") {
                android.view.inspector.WindowInspector.getGlobalWindowViews().forEach(::collect)
            }
            recoverExistingHosts(component, views)
        }
    }

    private const val TAG = "NotificationHeader"
    private const val HEADER_CLASS = "com.android.systemui.qs.MiuiNotificationHeaderView"
    private const val CLOCK_CLASS = "com.android.systemui.statusbar.views.MiuiClock"
    private const val EXPAND_CONTROLLER_CLASS =
        "com.android.systemui.controlcenter.shade.NotificationHeaderExpandController"
    private const val COMBINED_HEADER_CLASS =
        "com.android.systemui.controlcenter.shade.CombinedHeaderController"
    private const val COMBINED_EXPAND_CONTROLLER_CLASS =
        "com.android.systemui.controlcenter.shade.CombinedHeaderExpandController"
    private const val SHADE_HEADER_HEIGHT_ANIMATOR_CLASS =
        "com.miui.systemui.shade.header.ShadeHeaderHeightAnimator"
    private const val NOTIFICATION_TOP_PADDING_CONTROLLER_CLASS =
        "com.android.systemui.shade.NotificationTopPaddingControllerImpl"
    private const val NOTIFICATION_PANEL_VIEW_CONTROLLER_CLASS =
        "com.android.systemui.shade.NotificationPanelViewController"
    private const val QUICK_SETTINGS_CONTROLLER_CLASS =
        "com.android.systemui.shade.QuickSettingsControllerImpl"
    private const val NOTIFICATION_STACK_CLASS =
        "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout"

    private val main = Handler(Looper.getMainLooper())
    private val clockSizing = NotificationHeaderClockSizing(::field, ::read,
        resolveClass = { it.toClassOrNull() }, timeScale = { timeScale },
        reportFailure = { DebugLog.w(TAG, "clock size restore failed", it) })
    private val layoutController = NotificationHeaderLayoutController(
        hostUsesVerticalMode = clockSizing::isVerticalMode,
        hostUsesLandscapeMode = clockSizing::isLandscapeMode
    ) { stage, error -> DebugLog.w(TAG, "$stage failed", error) }
    private val shadeHeaderHeightAnimators = generationMainResource(WeakHashMap<Any, Boolean>()) { it.clear() }
    private val appliedClipHeights = generationMainResource(WeakHashMap<Any, Float>()) { it.clear() }
    private val notificationTopPaddingControllers = generationMainResource(WeakHashMap<Any, Boolean>()) { it.clear() }
    private val resettingHeaders = generationMainResource(IdentityHashMap<ViewGroup, Int>()) { it.clear() }
    private val notificationTopPaddingRefreshDepth = ThreadLocal<Int>()
    private val notificationClockPositionDepth = ThreadLocal<Int>()

    private var hideCarrier by generationState { false }
    private var hideTime by generationState { false }
    private var hideDate by generationState { false }
    private var dateAboveTime by generationState { false }
    private var dateAlignment by generationState { NotificationHeaderModel.ALIGN_START }
    private var timeAlignment by generationState { NotificationHeaderModel.ALIGN_START }
    private var timeScale by generationState { NotificationHeaderModel.DEFAULT_TIME_SCALE }
    private var restoring by generationState { false }
    private var generatedCallbacks: NotificationHeaderCallbacks.GeneratedCallbacks? by generationState { null }
    private var clipAnimatorUpdate: Method? by generationState { null }

    override fun saveHotReloadState(): Any = HostAccess.onMain {
        listOf(NotificationHeaderRegistry.headerRoots(), clockSizing.controllers(),
            shadeHeaderHeightAnimators.keys.toList(), notificationTopPaddingControllers.keys.toList())
    }

    override fun restoreHotReloadState(state: Any?) {
        val saved = state as? List<*> ?: return
        HostAccess.onMain {
            (saved.getOrNull(1) as? List<*>)?.filterNotNull()?.forEach(clockSizing::applyClockSize)
            (saved.getOrNull(2) as? List<*>)?.filterNotNull()?.forEach { shadeHeaderHeightAnimators[it] = true }
            (saved.getOrNull(3) as? List<*>)?.filterNotNull()?.forEach { notificationTopPaddingControllers[it] = true }
            (saved.getOrNull(0) as? List<*>)?.filterIsInstance<ViewGroup>()?.forEach(::applyHeader)
        }
    }

    /** Rebind already-created native hosts; inflation and constructors do not run on replacement. */
    internal fun recoverExistingHosts(component: Any?, views: List<View>): List<ViewGroup> {
        val combined = component?.let { HostAccess.provider(it, "combinedHeaderControllerProvider") }
        val roots = (views.filterIsInstance<ViewGroup>().filter { it.javaClass.name == HEADER_CLASS } +
            listOfNotNull(combined?.let { read(it, "notificationHeaderView") as? ViewGroup }) +
            layoutController.roots()).distinct()
        component?.let { host ->
            HostAccess.provider(host, "shadeHeaderHeightAnimatorProvider")?.let {
                shadeHeaderHeightAnimators[it] = true
            }
            HostAccess.provider(host, "notificationTopPaddingControllerImplProvider")?.let {
                notificationTopPaddingControllers[it] = true
            }
            HostAccess.provider(host, "notificationHeaderExpandControllerProvider")?.let(clockSizing::applyClockSize)
        }
        roots.forEach { root ->
            guarded("existing header layout") {
                // Include the cached header while detached so its next attachment uses current options.
                if (hasHeaderWork()) layoutController.apply(root, root.rootWindowInsets)
                applyHeader(root)
            }
        }
        component?.let { HostAccess.provider(it, "notificationHeaderExpandControllerProvider") }
            ?.takeIf { hasHeaderWork() }?.let(::replayExpansion)
        syncShadeHeaderClipHeight()
        refreshNotificationTopPadding()
        DebugLog.i(TAG, "hot reload header hosts=${roots.size} sizeControllers=${clockSizing.controllerSizes.size}")
        return roots
    }

    /**
     * Anything to do for the living header. While nothing is configured this is false, so the
     * retained hooks behave exactly like a stock header instead of replaying stale options.
     */
    private fun hasHeaderWork(): Boolean = hideCarrier || hideTime || hideDate || dateAboveTime ||
        dateAlignment != NotificationHeaderModel.ALIGN_START || timeAlignment != NotificationHeaderModel.ALIGN_START ||
        timeScale != NotificationHeaderModel.DEFAULT_TIME_SCALE

    /**
     * Applies an accepted notification-header snapshot to every living header.
     *
     * The options are re-read from the acknowledged preferences, pushed into the layout
     * controller, and each known header (plus the expand controller that owns the clock size) is
     * re-applied. Turning every option off restores the native host state here; it never relies on
     * the host rebuilding the header.
     */
    fun refreshSettings() {
        val previousWork = hasHeaderWork()
        hideCarrier = settingNotificationHeaderHideCarrier
        hideTime = settingNotificationHeaderHideTime
        hideDate = settingNotificationHeaderHideDate
        dateAboveTime = settingNotificationHeaderDateAboveTime
        dateAlignment = NotificationHeaderModel.normalizeAlignment(
            settingNotificationHeaderDateAlignment
        )
        timeAlignment = NotificationHeaderModel.normalizeAlignment(
            settingNotificationHeaderTimeAlignment
        )
        timeScale = NotificationHeaderModel.normalizeTimeScale(settingGetNotificationHeaderTimeScale)
        layoutController.configure(
            NotificationHeaderLayoutController.Options(
                hideCarrier = hideCarrier,
                hideTime = hideTime,
                hideDate = hideDate,
                dateAboveTime = dateAboveTime,
                dateAlignment = dateAlignment,
                timeAlignment = timeAlignment,
                timeScale = timeScale
            )
        )
        val work = hasHeaderWork()
        main.post {
            guarded("settings refresh") {
                val roots = (layoutController.roots() + NotificationHeaderRegistry.headerRoots()).distinct()
                if (!work) {
                    // Release everything this module owns in the header before the native values
                    // are applied; the sessions are dropped so the next enable rebuilds them.
                    layoutController.restoreAll()
                    val sizedControllers = clockSizing.controllerSizes.keys.toList()
                    clockSizing.restore()
                    sizedControllers.forEach { guarded("restore expansion") { replayExpansion(it) } }
                    roots.forEach { guarded("restore header host") {
                        updateCarrierFromHost(it)
                        it.requestLayout()
                    } }
                    syncShadeHeaderClipHeight()
                    refreshNotificationTopPadding()
                } else {
                    roots.forEach { guarded("header settings apply") { layoutController.apply(it, it.rootWindowInsets); applyHeader(it) } }
                    clockSizing.controllers().forEach { guarded("clock size apply") { clockSizing.applyClockSize(it); replayExpansion(it) } }
                    refreshNotificationTopPadding()
                }
            }
        }
        DebugLog.i(TAG, "settings applied work=" + work + " previous=" + previousWork +
            " roots=" + layoutController.roots().size)
    }

    private fun replayExpansion(controller: Any) {
        NotificationHeaderExpansionReplay.replay(controller, generatedCallbacks?.notificationExpansion)
    }

    override fun onPrepareHotReload() {
        restoring = true
        main.removeCallbacksAndMessages(null)
        val restore = {
            val headerRoots = layoutController.roots()
            layoutController.restoreAll()
            shadeHeaderHeightAnimators.keys.toList().forEach(::restoreShadeHeaderClipHeight)
            refreshNotificationTopPadding()
            headerRoots.forEach(::updateCarrierFromHost)
            val sizedControllers = clockSizing.controllerSizes.keys.toList()
            clockSizing.restore()
            sizedControllers.forEach { guarded("restore native expansion") { replayExpansion(it) } }
            clockSizing.clear()
            shadeHeaderHeightAnimators.clear()
            appliedClipHeights.clear()
            notificationTopPaddingControllers.clear()
            resettingHeaders.clear()
            notificationTopPaddingRefreshDepth.remove()
            notificationClockPositionDepth.remove()
            clockSizing.clearConfigMethods()
            generatedCallbacks = null
            clipAnimatorUpdate = null
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            restore()
        } else {
            val latch = CountDownLatch(1)
            main.post { try { restore() } finally { latch.countDown() } }
            check(latch.await(5, TimeUnit.SECONDS)) { "notification header cleanup timed out" }
        }

        dateAlignment = NotificationHeaderModel.ALIGN_START
        timeAlignment = NotificationHeaderModel.ALIGN_START
        timeScale = NotificationHeaderModel.DEFAULT_TIME_SCALE
    }

    override fun onHook() {
        restoring = false
        hideCarrier = settingNotificationHeaderHideCarrier
        hideTime = settingNotificationHeaderHideTime
        hideDate = settingNotificationHeaderHideDate
        dateAboveTime = settingNotificationHeaderDateAboveTime
        dateAlignment = NotificationHeaderModel.normalizeAlignment(
            settingNotificationHeaderDateAlignment
        )
        timeAlignment = NotificationHeaderModel.normalizeAlignment(
            settingNotificationHeaderTimeAlignment
        )
        timeScale = NotificationHeaderModel.normalizeTimeScale(
            settingGetNotificationHeaderTimeScale
        )
        layoutController.configure(
            NotificationHeaderLayoutController.Options(
                hideCarrier = hideCarrier,
                hideTime = hideTime,
                hideDate = hideDate,
                dateAboveTime = dateAboveTime,
                dateAlignment = dateAlignment,
                timeAlignment = timeAlignment,
                timeScale = timeScale
            )
        )
        layoutController.setNotificationReserveChangedListener {
            syncShadeHeaderClipHeight()
            refreshNotificationTopPadding()
        }

        val hasViewWork = hideCarrier || hideTime || hideDate || dateAboveTime ||
            dateAlignment != NotificationHeaderModel.ALIGN_START ||
            timeAlignment != NotificationHeaderModel.ALIGN_START
        val hasSizeWork = timeScale != NotificationHeaderModel.DEFAULT_TIME_SCALE
        // The header hooks stay installed for the process generation (RuntimeSettingsGroups
        // .HEADER owns these keys). Every entry point re-reads the current options through
        // layoutController and [hasHeaderWork], so a first enable, a size change or a disable is
        // applied by [refreshSettings] to the living header instead of needing a restart.
        installHeaderHooks()
        installClockSizeHooks()
        installHeaderHeightAccounting()
        hookParam.appInfo?.sourceDir?.let { apkPath ->
            prepareCachedDexTargets(
                name = "systemui.notification_header_callbacks",
                resolve = {
                    NotificationHeaderCallbacks.resolve(apkPath, dexCacheDirectory, classLoader, hookParam.appInfo)
                },
                install = { callbacks ->
                    generatedCallbacks = callbacks
                    installGeneratedCallbackHooks(callbacks)
                }
            )
        }
        DebugLog.hookRegistered(
            TAG,
            "new-control-center header carrier=$hideCarrier time=$hideTime date=$hideDate " +
                "dateAbove=$dateAboveTime dateAlign=$dateAlignment timeAlign=$timeAlignment " +
                "timeScale=$timeScale"
        )
    }

    private fun installHeaderHooks() {
        val headerClass = HEADER_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, HEADER_CLASS, "class not found")
            return
        }
        // Native CombinedHeaderController writes this alpha for direct panel opening and each
        // notification/Control Center handover frame. Reuse the shared framework subscription.
        ViewVisibilityRouter.alpha(this, headerClass, after = { view ->
            val root = view as? ViewGroup
            if (!restoring && root != null && layoutController.contains(root)) {
                guarded("notification mask visibility") { syncShadeHeaderClipHeight() }
            }
        })
        val lifecycleMethods = listOf(
            "onFinishInflate" to false,
            "onAttachedToWindow" to false,
            "updateLayout" to true,
            "updateHeaderResources" to true,
            "updateFlipResources" to true,
            "updateCarrierText\$1" to true
        )
        var hookCount = 0
        lifecycleMethods.forEach { (name, resetsLayout) ->
            headerClass.declaredMethods.filter { it.name == name && it.parameterCount == 0 }
                .forEach { method ->
                    deoptimize(method)
                    method.hook {
                        if (resetsLayout) before { param ->
                            if (!restoring) guarded("$name before layout") {
                                (param.thisObject as? ViewGroup)?.let(::beginHostLayoutReset)
                            }
                        }
                        after { param ->
                            if (!restoring) guarded(name) {
                                val root = param.thisObject as? ViewGroup ?: return@guarded
                                if (resetsLayout) endHostLayoutReset(root) else applyHeader(root)
                            }
                        }
                    }
                    hookCount++
                }
        }

        val hostConfigurationCallbacks = setOf(
            "onConfigChanged",
            "onConfigurationChanged",
            "onDensityOrFontScaleChanged",
            "onMaxBoundsChanged",
            "onUiModeChanged"
        )
        headerClass.declaredMethods
            .filter { it.name in hostConfigurationCallbacks }
            .forEach { method ->
                deoptimize(method)
                method.hook {
                    before { param ->
                        if (!restoring) guarded("${method.name} begin") {
                            (param.thisObject as? ViewGroup)?.let(::beginHostLayoutReset)
                        }
                    }
                    after { param ->
                        if (!restoring) guarded("${method.name} end") {
                            (param.thisObject as? ViewGroup)?.let(::endHostLayoutReset)
                        }
                    }
                }
                hookCount++
            }

        headerClass.declaredMethods
            .filter { it.name == "onDetachedFromWindow" && it.parameterCount == 0 }
            .forEach { method ->
                deoptimize(method)
                method.hook {
                    after { param ->
                        if (!restoring) guarded("header detach") {
                            (param.thisObject as? ViewGroup)?.let { root ->
                                resettingHeaders.remove(root)
                                layoutController.release(root)
                                updateCarrierFromHost(root)
                                syncShadeHeaderClipHeight()
                            }
                        }
                    }
                }
                hookCount++
            }

        ViewGroup::class.java.declaredMethods
            .firstOrNull {
                it.name == "dispatchApplyWindowInsets" &&
                    it.parameterTypes.contentEquals(arrayOf(WindowInsets::class.java))
            }?.let { method ->
                method.hook {
                    after { param ->
                        if (!restoring) guarded("header insets") {
                            val root = param.thisObject as? ViewGroup ?: return@guarded
                            if (resettingHeaders.containsKey(root) || !layoutController.contains(root)) return@guarded
                            layoutController.apply(root, param.args.firstOrNull() as? WindowInsets)
                            syncShadeHeaderClipHeight()
                            refreshNotificationTopPadding()
                        }
                    }
                }
                hookCount++
            }

        val clockClass = CLOCK_CLASS.toClassOrNull()
        listOf("setPolicyVisibility", "updateClockVisibility", "onAttachedToWindow")
            .forEach { name ->
                clockClass?.declaredMethods
                    ?.filter { it.name == name }
                    ?.forEach { method ->
                        deoptimize(method)
                        method.hook {
                            after { param ->
                                if (!restoring) guarded("$name visibility") {
                                    (param.thisObject as? View)?.let(::enforceVisibility)
                                }
                            }
                        }
                        hookCount++
                    }
            }

        if (hookCount == 0) {
            DebugLog.hookSkipped(TAG, "notification header view hooks", "no hook methods found")
        }
    }

    private fun applyHeader(root: ViewGroup) {
        com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationHeaderRegistry.noteHeaderRoot(root)
        if (!hasHeaderWork() || !root.isAttachedToWindow || resettingHeaders.containsKey(root)) return
        layoutController.apply(root, root.rootWindowInsets)
        val time = layoutController.views(root)?.time as? TextView ?: return
        // Text/content and measured width can settle after the lifecycle/resource callback.
        main.post {
            if (!restoring && layoutController.onClockTextChanged(time)) {
                syncShadeHeaderClipHeight()
                refreshNotificationTopPadding()
            }
        }
        syncShadeHeaderClipHeight()
        refreshNotificationTopPadding()
    }

    private fun beginHostLayoutReset(root: ViewGroup) {
        resettingHeaders[root] = (resettingHeaders[root] ?: 0) + 1
        layoutController.beforeHostLayoutReset(root)
    }

    private fun endHostLayoutReset(root: ViewGroup) {
        val depth = resettingHeaders[root] ?: return
        if (depth > 1) {
            resettingHeaders[root] = depth - 1
            return
        }
        resettingHeaders.remove(root)
        applyHeader(root)
        main.post { if (!restoring) applyHeader(root) }
    }

    private fun enforceVisibility(view: View) {
        if (layoutController.rootFor(view) == null) return
        layoutController.enforceVisibility(view)
        syncShadeHeaderClipHeight()
        refreshNotificationTopPadding()
    }

    private fun installHeaderHeightAccounting() {
        installNotificationTopPaddingHook()
        installShadeHeaderClipHooks()

        NOTIFICATION_STACK_CLASS.toClassOrNull()
            ?.let { HostSelect.method(it) { name("setOwnScrollY"); paramCount(4) } }
            ?.let { method ->
                method.hook {
                    after { param -> guarded("notification list scroll") {
                        val scrollY = (read(param.thisObject, "mOwnScrollY") as? Number)?.toInt()
                            ?: (param.args.getOrNull(3) as? Number)?.toInt()
                            ?: return@guarded
                        layoutController.updateScrollForAll(scrollY)
                        syncShadeHeaderClipHeight()
                    } }
                }
            }
    }

    private fun installGeneratedCallbackHooks(callbacks: NotificationHeaderCallbacks.GeneratedCallbacks) {
        callbacks.notificationExpansion?.let { method ->
            method.hook {
                after { guarded("notification expansion height") {
                    if (layoutController.onNativeExpansionChanged()) {
                        refreshNotificationTopPadding()
                    }
                    syncShadeHeaderClipHeight()
                } }
            }
        } ?: DebugLog.hookSkipped(TAG, "notification expansion callback", "unique DexKit target not found")

        callbacks.combinedExpansion?.let { method ->
            method.hook {
                after { param -> guarded("header stretch translation") {
                    val owner = readOuter(param.thisObject, COMBINED_EXPAND_CONTROLLER_CLASS)
                        ?: return@guarded
                    val lazy = read(owner, "headerController") ?: return@guarded
                    val combined = invokeNoArgs(lazy, "get") ?: return@guarded
                    val root = read(combined, "notificationHeaderView") as? ViewGroup
                        ?: return@guarded
                    val translation = (param.args.firstOrNull() as? Number)?.toFloat() ?: 0f
                    layoutController.updateStretchTranslation(root, translation)
                    syncShadeHeaderClipHeight()
                } }
            }
        } ?: DebugLog.hookSkipped(TAG, "combined header stretch callback", "unique DexKit target not found")

        callbacks.combinedHeaderConfiguration?.let { method ->
            deoptimize(method)
            method.hook {
                before { param -> guarded("shade header configuration before") {
                    val owner = readOuter(param.thisObject, COMBINED_HEADER_CLASS) ?: return@guarded
                    val root = read(owner, "notificationHeaderView") as? ViewGroup
                        ?: return@guarded
                    beginHostLayoutReset(root)
                } }
                after { param -> guarded("shade header configuration") {
                    val owner = readOuter(param.thisObject, COMBINED_HEADER_CLASS) ?: return@guarded
                    val root = read(owner, "notificationHeaderView") as? ViewGroup
                        ?: return@guarded
                    endHostLayoutReset(root)
                    syncShadeHeaderClipHeight()
                } }
            }
        } ?: DebugLog.hookSkipped(TAG, "combined header configuration callback", "unique DexKit target not found")

        callbacks.expandConfiguration?.let { method ->
            deoptimize(method)
            method.hook {
                after { param -> guarded("clock size config") {
                    readOuter(param.thisObject, EXPAND_CONTROLLER_CLASS)?.let { controller ->
                        clockSizing.applyClockSize(controller)
                        replayExpansion(controller)
                    }
                } }
            }
        } ?: DebugLog.hookSkipped(TAG, "expand-controller configuration callback", "unique DexKit target not found")
    }

    private fun installShadeHeaderClipHooks() {
        val animatorClass = SHADE_HEADER_HEIGHT_ANIMATOR_CLASS.toClassOrNull() ?: run { DebugLog.hookSkipped("NotificationHeaderHooker", "$SHADE_HEADER_HEIGHT_ANIMATOR_CLASS", "not found on host"); return }
        animatorClass.hookAllConstructors {
            after { param -> guarded("shade header height animator capture") {
                shadeHeaderHeightAnimators[param.thisObject] = true
                syncShadeHeaderClipHeight(param.thisObject)
            } }
        }
        animatorClass.declaredMethods
            .filter { it.name == "updateAnimateHeight" && it.parameterCount == 2 }
            .forEach { method ->
                method.hook {
                    after { param -> guarded("shade header clip height") {
                        shadeHeaderHeightAnimators[param.thisObject] = true
                        syncShadeHeaderClipHeight(param.thisObject, nativeUpdated = true)
                    } }
                }
            }
    }

    private fun syncShadeHeaderClipHeight() {
        shadeHeaderHeightAnimators.keys.toList().forEach(::syncShadeHeaderClipHeight)
    }

    private fun syncShadeHeaderClipHeight(heightAnimator: Any, nativeUpdated: Boolean = false) {
        val shadeLazy = read(heightAnimator, "shadeHeaderController") ?: return
        val shadeController = invokeNoArgs(shadeLazy, "get") ?: return
        val current = invokeNoArgs(shadeController, "getCurrent") ?: return
        if (current.javaClass.name != COMBINED_HEADER_CLASS) return
        val root = read(current, "notificationHeaderView") as? ViewGroup ?: return
        val headerHeight = invokeNoArgs(current, "getHeight") as? Number ?: return
        val isCustomPortrait = layoutController.isCustomPortrait(root)
        val extraHeight = if (isCustomPortrait) layoutController.notificationPaddingExtra(root) else 0
        val scrollOffset = if (isCustomPortrait) layoutController.scrollY(root) else 0
        val targetHeight = NotificationHeaderMotionModel.clipHeight(
            headerHeight.toFloat(), extraHeight, scrollOffset,
            if (isCustomPortrait && !restoring && root.isVisible) root.alpha else 0f
        )
        val previous = appliedClipHeights[heightAnimator]
        val nativeHeight = headerHeight.toFloat()
        if (targetHeight == nativeHeight && previous == null) return
        // Native updateAnimateHeight can either reset the animator or skip its write when its
        // cached height is unchanged. Keep ownership until we have restored our own correction.
        if (targetHeight == previous && !nativeUpdated) return
        val animator = read(heightAnimator, "animator") ?: return
        val update = clipAnimatorUpdate?.takeIf { it.declaringClass.isInstance(animator) }
            ?: animator.javaClass.methods.singleOrNull {
                it.name == "update" && it.returnType == Void.TYPE &&
                    it.parameterTypes.map { parameter -> parameter.name } == listOf(
                        "float", "miuix.animation.base.AnimConfig", "boolean"
                    )
            }?.also { clipAnimatorUpdate = it } ?: return
        update.invoke(animator, targetHeight, null, false)
        if (targetHeight == nativeHeight) appliedClipHeights.remove(heightAnimator)
        else appliedClipHeights[heightAnimator] = targetHeight
    }

    private fun restoreShadeHeaderClipHeight(heightAnimator: Any) {
        syncShadeHeaderClipHeight(heightAnimator)
    }

    private fun installNotificationTopPaddingHook() {
        val controllerClass = NOTIFICATION_TOP_PADDING_CONTROLLER_CLASS.toClassOrNull() ?: run { DebugLog.hookSkipped("NotificationHeaderHooker", "$NOTIFICATION_TOP_PADDING_CONTROLLER_CLASS", "not found on host"); return }
        controllerClass.declaredMethods
            .filter { it.name == "getTopPadding" && it.parameterCount == 0 }
            .forEach { method ->
                method.hook {
                    after { param -> guarded("custom notification top padding") {
                        val owner = param.thisObject
                        notificationTopPaddingControllers[owner] = true
                        if ((notificationTopPaddingRefreshDepth.get() ?: 0) == 0) return@guarded
                        if (!isUseControlCenter(owner) || isKeyguardOrUnoccluded(owner)) {
                            return@guarded
                        }
                        val root = notificationHeaderRoot(owner) ?: return@guarded
                        if (!layoutController.isCustomPortrait(root)) return@guarded
                        val extra = layoutController.notificationPaddingExtra(root)
                        if (extra <= 0) return@guarded
                        val stock = (param.result as? Number)?.toFloat() ?: return@guarded
                        param.result = stock + extra
                    } }
                }
            }

        val panelClass = NOTIFICATION_PANEL_VIEW_CONTROLLER_CLASS.toClassOrNull() ?: run { DebugLog.hookSkipped("NotificationHeaderHooker", "$NOTIFICATION_PANEL_VIEW_CONTROLLER_CLASS", "not found on host"); return }
        panelClass.declaredMethods
            .filter { it.name == "requestScrollerTopPaddingUpdate" && it.parameterCount == 0 }
            .forEach { method ->
                method.hook {
                    before {
                        notificationTopPaddingRefreshDepth.set(
                            (notificationTopPaddingRefreshDepth.get() ?: 0) + 1
                        )
                    }
                    after {
                        val depth = notificationTopPaddingRefreshDepth.get() ?: 0
                        if (depth <= 1) notificationTopPaddingRefreshDepth.remove()
                        else notificationTopPaddingRefreshDepth.set(depth - 1)
                    }
                }
            }
        panelClass.declaredMethods
            .filter {
                it.name == "positionClockAndNotifications" && it.parameterCount == 1 &&
                    it.parameterTypes[0] == Boolean::class.javaPrimitiveType
            }
            .forEach { method ->
                method.hook {
                    before {
                        notificationClockPositionDepth.set(
                            (notificationClockPositionDepth.get() ?: 0) + 1
                        )
                    }
                    after {
                        val depth = notificationClockPositionDepth.get() ?: 0
                        if (depth <= 1) notificationClockPositionDepth.remove()
                        else notificationClockPositionDepth.set(depth - 1)
                    }
                }
            }

        val qsControllerClass = QUICK_SETTINGS_CONTROLLER_CLASS.toClassOrNull() ?: run { DebugLog.hookSkipped("NotificationHeaderHooker", "$QUICK_SETTINGS_CONTROLLER_CLASS", "not found on host"); return }
        qsControllerClass.declaredMethods
            .filter { it.name == "getHeaderHeight" && it.parameterCount == 0 }
            .forEach { method ->
                method.hook {
                    after { param -> guarded("notification-only header height") {
                        if ((notificationClockPositionDepth.get() ?: 0) == 0) return@guarded
                        val panelLazy = read(param.thisObject, "mPanelViewControllerLazy")
                            ?: return@guarded
                        val panel = invokeNoArgs(panelLazy, "get") ?: return@guarded
                        val extra = notificationExtraForPanel(panel)
                        if (extra <= 0) return@guarded
                        val stock = (param.result as? Number)?.toInt() ?: return@guarded
                        param.result = stock + extra
                    } }
                }
            }
    }

    private fun isUseControlCenter(topPaddingController: Any): Boolean {
        val controller = read(topPaddingController, "controlCenterSettingsController") ?: return false
        return invokeNoArgs(controller, "isUseControlCenter") as? Boolean ?: false
    }

    private fun isKeyguardOrUnoccluded(topPaddingController: Any): Boolean {
        val statusBarState = read(topPaddingController, "statusBarStateController")
            ?.let { invokeNoArgs(it, "getState") as? Number }
            ?.toInt() ?: return true
        if (statusBarState == KEYGUARD_STATE) return true

        val manager = read(topPaddingController, "notifUnoccludedManager") ?: return true
        val state = read(manager, "notifUnoccludedState") ?: return true
        val delegate = read(state, "\$\$delegate_0") ?: state
        return invokeNoArgs(delegate, "getValue") as? Boolean ?: true
    }

    private fun notificationHeaderRoot(topPaddingController: Any): ViewGroup? {
        val heightAnimatorLazy = read(topPaddingController, "shadeHeaderHeightAnimator") ?: return null
        val heightAnimator = invokeNoArgs(heightAnimatorLazy, "get") ?: return null
        val shadeControllerLazy = read(heightAnimator, "shadeHeaderController") ?: return null
        val shadeController = invokeNoArgs(shadeControllerLazy, "get") ?: return null
        val current = invokeNoArgs(shadeController, "getCurrent") ?: return null
        if (current.javaClass.name != COMBINED_HEADER_CLASS) return null
        return read(current, "notificationHeaderView") as? ViewGroup
    }

    private fun notificationExtraForPanel(panelController: Any): Int {
        val injector = read(panelController, "mNotifInjector") ?: return 0
        val topPaddingController = read(injector, "topPaddingController") ?: return 0
        if (!isUseControlCenter(topPaddingController) || isKeyguardOrUnoccluded(topPaddingController)) {
            return 0
        }
        if (read(panelController, "mSplitShadeEnabled") as? Boolean == true) return 0
        val root = notificationHeaderRoot(topPaddingController) ?: return 0
        if (!layoutController.isCustomPortrait(root)) return 0
        return layoutController.notificationPaddingExtra(root)
    }

    private fun refreshNotificationTopPadding() {
        notificationTopPaddingControllers.keys.toList().forEach { controller ->
            guarded("notification top padding refresh") {
                val panelControllerLazy = read(controller, "notificationPanelViewController")
                    ?: return@guarded
                val panelController = invokeNoArgs(panelControllerLazy, "get") ?: return@guarded
                invokeWithBoolean(panelController, "positionClockAndNotifications", false)
            }
        }
    }

    private fun installClockSizeHooks() {
        val controllerClass = EXPAND_CONTROLLER_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, EXPAND_CONTROLLER_CLASS, "class not found")
            return
        }
        controllerClass.hookAllConstructors {
            after { param -> guarded("expand controller constructor") {
                clockSizing.applyClockSize(param.thisObject)
            } }
        }

        CLOCK_CLASS.toClassOrNull()?.declaredMethods
            ?.filter { it.name == "updateTime" && it.parameterCount == 0 }
            ?.forEach { method ->
                deoptimize(method)
                method.hook {
                    after { param -> guarded("expanded clock text width") {
                        val clock = param.thisObject as? TextView ?: return@guarded
                        if (layoutController.rootFor(clock) == null) return@guarded
                        main.post {
                            if (!restoring && layoutController.onClockTextChanged(clock)) {
                                syncShadeHeaderClipHeight()
                                refreshNotificationTopPadding()
                            }
                        }
                    } }
                }
            }
    }

    private fun read(owner: Any, name: String): Any? = field(owner.javaClass, name)?.get(owner)

    // Expansion/stretch callbacks call this every frame; the outer-field shape is per class.
    private fun readOuter(callback: Any, ownerClassName: String): Any? = runCatching {
        HostAccess.cached(callback.javaClass, "notification-header:outer:$ownerClassName", Field::class.java) {
            val ownerClass = classLoader.loadClass(ownerClassName)
            val candidates = mutableListOf<Field>()
            var current: Class<*>? = callback.javaClass
            while (current != null) {
                candidates += current.declaredFields.filter { ownerClass.isAssignableFrom(it.type) }
                current = current.superclass
            }
            candidates.singleOrNull()?.apply { isAccessible = true }
        }?.get(callback)
    }.getOrNull()

    private fun invokeNoArgs(owner: Any, name: String): Any? = runCatching {
        HostAccess.publicMethod(owner.javaClass, name, accessible = false)?.invoke(owner)
    }.getOrNull()

    private fun invokeWithBoolean(owner: Any, name: String, value: Boolean): Any? = runCatching {
        HostAccess.publicMethod(owner.javaClass, name, Boolean::class.javaPrimitiveType!!, accessible = false)?.invoke(owner, value)
    }.getOrNull()

    private fun updateCarrierFromHost(root: ViewGroup) {
        runCatching {
            root.javaClass.methods.firstOrNull {
                it.name == "updateCarrierText\$1" && it.parameterCount == 0
            }?.invoke(root)
        }.onFailure { DebugLog.w(TAG, "failed to restore carrier visibility", it) }
    }

    private fun field(type: Class<*>, name: String): Field? = HostAccess.field(type, name)

    private inline fun guarded(stage: String, block: () -> Unit) {
        runCatching(block).onFailure { DebugLog.w(TAG, "$stage failed", it) }
    }

    private const val KEYGUARD_STATE = 1
}
