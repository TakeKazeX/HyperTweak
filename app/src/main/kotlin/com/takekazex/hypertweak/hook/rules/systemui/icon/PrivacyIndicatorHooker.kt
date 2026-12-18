package com.takekazex.hypertweak.hook.rules.systemui.icon

import android.os.Handler
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.PrivacyIndicatorPolicy
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.ResourceLookup
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Controls where privacy indicators appear and hides status-bar prompts for excluded apps. */
internal object PrivacyIndicatorHooker : StaticHooker() {
    private const val TAG = "PrivacyIndicator"
    private const val CONTROLLER = "com.android.systemui.statusbar.privacy.MiuiPrivacyControllerImpl"
    private const val FLARES = "com.android.systemui.statusbar.privacy.MiuiPrivacyFlaresDotController"
    private const val HOME_PRIVACY = "com.android.systemui.statusbar.phone.MiuiHomePrivacyController"
    private const val KEYGUARD_STATUS_BAR = "com.android.systemui.statusbar.phone.MiuiKeyguardStatusBarView"
    private const val CC_HEADER = "com.android.systemui.controlcenter.shade.ControlCenterHeaderController"
    private const val CC_PRIVACY_VIEW = "com.android.systemui.controlcenter.shade.MiuiPrivacyContainerView"
    private const val CC_FAKE_PRIVACY_VIEW = "com.android.systemui.controlcenter.shade.MiuiFakePrivacyContainerView"
    private const val QS_HEADER = "com.android.systemui.qs.MiuiQSHeaderView"
    private const val HISTORY_TRACKER = "com.android.systemui.statusbar.privacy.MiuiPrivacyHistoryTracker"
    private const val PHONE_STATUS_BAR = "com.android.systemui.statusbar.phone.MiuiPhoneStatusBarView"
    private const val DEPENDENCY = "com.android.systemui.Dependency"

    private const val MSG_SHOW_FLARES = 10
    private const val MSG_HIDE_FLARES = 11
    private const val MSG_DELAY_CHECK_FLARES = 13

    private val settingMode by hookSetting(PrivacyIndicatorPolicy.MODE_DEFAULT) {
        Preferences.iconConfig().controlCenter.privacyIndicatorMode
    }
    private val settingExcludedApps by hookSetting(emptySet<String>()) {
        Preferences.iconConfig().controlCenter.privacyExcludedApps
    }

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled(): Boolean =
        PrivacyIndicatorPolicy.isHookActive(settingMode, settingExcludedApps)

    private var installed by generationState { false }
    private var mode by generationState { PrivacyIndicatorPolicy.MODE_DEFAULT }
    private var excludedApps by generationState { emptySet<String>() }
    @Volatile
    private var retiring = false
    private var privacyController: WeakReference<Any>? by generationState { null }
    private var dependencyClass: Class<*>? by generationState { null }
    private var dependencyGet: Method? by generationState { null }
    private var dependency: Any? by generationState { null }
    private var controllerClass: Class<*>? by generationState { null }
    private var lastStatusBarSuppressed: Boolean? by generationState { null }
    private var reapplying by generationState { false }

    init {
        generationCleanup { retiring = true }
        hostRecovery(HostRecoveryPhase.WINDOWS, icons = true) {
            reapplyLivingController()
        }
    }

    override fun onHook() {
        if (!isMainProcess) return
        installed = true
        retiring = false
        mode = settingMode
        excludedApps = settingExcludedApps
        lastStatusBarSuppressed = null

        val controllerType = CONTROLLER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, CONTROLLER, "not found on host")
            return
        }
        val dependencyType = DEPENDENCY.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, DEPENDENCY, "not found on host")
            return
        }
        controllerClass = controllerType
        dependencyClass = dependencyType
        dependencyGet = dependencyType.declaredMethods.singleOrNull {
            it.name == "getDependencyInner" && it.parameterTypes.contentEquals(arrayOf(Class::class.java))
        }?.apply { isAccessible = true }

        deoptimizeCallers(controllerType)
        hookController(controllerType)
        hookFlares()
        hookHomePrivacy()
        hookKeyguardStatusBar()
        hookControlCenterHeader()
        hookControlCenterPrivacyViews()
        hookQsHeader()
        hookHistoryTracker()

        HostAccess.onMain {
            if (!retiring && installed) reapplyLivingController()
        }
        DebugLog.hookRegistered(TAG, "privacy indicator mode=$mode excluded=${excludedApps.size}")
    }

    fun refreshSettings() {
        HostAccess.onMain {
            mode = settingMode
            excludedApps = settingExcludedApps
            lastStatusBarSuppressed = null
            if (!installed) return@onMain
            reapplyLivingController()
        }
    }

    internal fun isStatusBarSuppressedNow(): Boolean {
        if (!installed || retiring || !isFeatureActive()) return false
        return isStatusBarSuppressed(resolvePrivacyController())
    }

    private fun isFeatureActive(): Boolean =
        PrivacyIndicatorPolicy.isHookActive(mode, excludedApps)

    private fun isControlCenterSuppressed(): Boolean =
        PrivacyIndicatorPolicy.shouldSuppressControlCenter(mode)

    private fun isStatusBarSuppressed(controller: Any? = resolvePrivacyController()): Boolean {
        if (PrivacyIndicatorPolicy.normalizeMode(mode) == PrivacyIndicatorPolicy.MODE_CONTROL_CENTER_ONLY) {
            return true
        }
        if (excludedApps.isEmpty()) return false
        val active = controller?.let(::activePackages).orEmpty()
        return PrivacyIndicatorPolicy.shouldSuppressStatusBar(mode, excludedApps, active)
    }

    private fun deoptimizeCallers(controllerType: Class<*>) {
        val controllerNames = setOf(
            "updatePrompt",
            "updateDotVisibility",
            "addPrivacyCallback",
            "addPromptContainer",
            "setStatus",
            "onPrivacyItemsChanged",
        )
        controllerType.declaredMethods.filter { it.name in controllerNames }.forEach(::deoptimize)
        "$CONTROLLER\$3".toClassOrNull()?.declaredMethods
            ?.filter { it.name == "handleMessage" && it.parameterCount == 1 }
            ?.forEach(::deoptimize)
        HOME_PRIVACY.toClassOrNull()?.declaredMethods
            ?.filter { it.name == "onPromptInfoChanged" || it.name == "updateStatusBarDotViewVisibility" }
            ?.forEach(::deoptimize)
        "$HOME_PRIVACY\$1".toClassOrNull()?.declaredMethods
            ?.filter { it.name == "onComplete" && it.parameterCount == 1 }
            ?.forEach(::deoptimize)
        PHONE_STATUS_BAR.toClassOrNull()?.declaredMethods
            ?.filter { it.name == "initDependence" }
            ?.forEach(::deoptimize)
        CC_HEADER.toClassOrNull()?.declaredMethods
            ?.filter {
                it.name == "onConfigChanged" || it.name == "onInit" ||
                    it.name == "onPromptInfoChanged" || it.name == "onScreenLayoutSizeChanged" ||
                    it.name == "updateCarrierAndPrivacyVisible"
            }
            ?.forEach(::deoptimize)
    }

    private fun hookController(type: Class<*>) {
        HostSelect.method(type) {
            name("updatePrompt")
            noParams()
        }?.hook(hookId = "$hookerName:controller-updatePrompt") {
            before { param ->
                privacyController = WeakReference(param.thisObject)
                if (!retiring && isFeatureActive()) guarded {
                    lastStatusBarSuppressed = isStatusBarSuppressed(param.thisObject)
                }
            }
        } ?: DebugLog.hookSkipped(TAG, "$CONTROLLER#updatePrompt()", "method not found")

        HostSelect.method(type) {
            name("updatePrompt")
            params(LinearLayout::class.java, Int::class.javaPrimitiveType!!)
        }?.hook(hookId = "$hookerName:controller-updatePrompt-container") {
            before { param ->
                privacyController = WeakReference(param.thisObject)
                if (retiring || !isFeatureActive()) return@before
                guarded {
                    val container = param.args.getOrNull(0) as? LinearLayout ?: return@guarded
                    val promptType = param.args.getOrNull(1) as? Int ?: return@guarded
                    when {
                        promptType == 2 && isControlCenterSuppressed() -> {
                            clearContainerView(container, "mini_state_container", hide = true)
                            setChildVisibility(container, "privacy_dot_image", View.GONE)
                            param.result = null
                        }
                        (promptType == 0 || promptType == 1 || promptType == 3) &&
                            isStatusBarSuppressed(param.thisObject) -> {
                            when (promptType) {
                                0 -> setChildVisibility(container, "privacy_dot_image", View.GONE)
                                3 -> {
                                    clearContainerView(container, "mini_state_container", hide = false)
                                    setField(param.thisObject, "mLastMiuiPromptInfo", 0)
                                    setField(param.thisObject, "mLastPackageName", null)
                                }
                            }
                            param.result = null
                        }
                    }
                }
            }
        } ?: DebugLog.hookSkipped(TAG, "$CONTROLLER#updatePrompt(LinearLayout,int)", "method not found")

        HostSelect.method(type) {
            name("updateDotVisibility")
            noParams()
        }?.hook(hookId = "$hookerName:controller-updateDotVisibility") {
            before { param ->
                privacyController = WeakReference(param.thisObject)
                if (retiring || !isFeatureActive()) return@before
                guarded {
                    if (!isStatusBarSuppressed(param.thisObject)) return@guarded
                    val handler = read(param.thisObject, "mMainHandler") as? Handler
                    handler?.removeMessages(MSG_SHOW_FLARES)
                    handler?.removeMessages(MSG_DELAY_CHECK_FLARES)
                    setField(param.thisObject, "isDelayCheck", false)
                    val flares = read(param.thisObject, "mPrivacyFlaresDotController")
                    if (flares != null && read(flares, "isShowing") == true) {
                        handler?.sendEmptyMessage(MSG_HIDE_FLARES)
                    }
                    param.result = null
                }
            }
        } ?: DebugLog.hookSkipped(TAG, "$CONTROLLER#updateDotVisibility()", "method not found")
    }

    private fun hookFlares() {
        val type = FLARES.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, FLARES, "not found on host")
            return
        }
        val showMethod = type.declaredMethods.singleOrNull {
            it.name == "show" && it.parameterCount == 6 && !Modifier.isAbstract(it.modifiers)
        } ?: run {
            DebugLog.hookSkipped(TAG, "$FLARES#show", "method not found")
            return
        }
        deoptimize(showMethod)
        showMethod.hook(hookId = "$hookerName:flares-show") {
            before { param ->
                if (retiring || !isFeatureActive()) return@before
                guarded {
                    if (!isStatusBarSuppressed()) return@guarded
                    if (read(param.thisObject, "isShowing") == true) {
                        invoke(param.thisObject, "hide")
                    }
                    param.result = null
                }
            }
        }
    }

    private fun hookHomePrivacy() {
        val type = HOME_PRIVACY.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, HOME_PRIVACY, "not found on host")
            return
        }
        HostSelect.method(type) {
            name("onPromptInfoChanged")
            paramCount(2)
        }?.hook(hookId = "$hookerName:home-onPromptInfoChanged") {
            before { param ->
                if (retiring || !isFeatureActive()) return@before
                guarded {
                    if (isStatusBarSuppressed()) {
                        param.args[0] = null
                        param.args[1] = null
                    }
                }
            }
        } ?: DebugLog.hookSkipped(TAG, "$HOME_PRIVACY#onPromptInfoChanged", "method not found")

        HostSelect.method(type) {
            name("updateStatusBarDotViewVisibility")
            noParams()
        }?.hook(hookId = "$hookerName:home-updateDot") {
            before { param ->
                if (retiring || !isFeatureActive()) return@before
                guarded {
                    if (!isStatusBarSuppressed()) return@guarded
                    (read(param.thisObject, "mDotView") as? View)?.let { dot ->
                        if (dot.visibility == View.VISIBLE) dot.visibility = View.INVISIBLE
                    }
                    param.result = null
                }
            }
        } ?: DebugLog.hookSkipped(TAG, "$HOME_PRIVACY#updateStatusBarDotViewVisibility", "method not found")
    }

    private fun hookKeyguardStatusBar() {
        val type = KEYGUARD_STATUS_BAR.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, KEYGUARD_STATUS_BAR, "not found on host")
            return
        }
        val method = HostSelect.method(type) {
            name("onPromptInfoChanged")
            paramCount(2)
        } ?: run {
            DebugLog.hookSkipped(TAG, "$KEYGUARD_STATUS_BAR#onPromptInfoChanged", "method not found")
            return
        }
        deoptimize(method)
        method.hook(hookId = "$hookerName:keyguard-onPromptInfoChanged") {
            before { param ->
                if (retiring || !isFeatureActive()) return@before
                guarded {
                    if (isStatusBarSuppressed()) {
                        param.args[0] = null
                        param.args[1] = null
                    }
                }
            }
        }
    }

    private fun hookControlCenterHeader() {
        val type = CC_HEADER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, CC_HEADER, "not found on host")
            return
        }
        HostSelect.method(type) {
            name("onPromptInfoChanged")
            paramCount(2)
        }?.hook(hookId = "$hookerName:cc-header-onPromptInfoChanged") {
            before { param ->
                if (retiring || !isFeatureActive()) return@before
                guarded {
                    if (isControlCenterSuppressed()) {
                        param.args[0] = null
                        param.args[1] = null
                    }
                }
            }
        } ?: DebugLog.hookSkipped(TAG, "$CC_HEADER#onPromptInfoChanged", "method not found")

        HostSelect.method(type) {
            name("updateCarrierAndPrivacyVisible")
            paramCount(2)
        }?.hook(hookId = "$hookerName:cc-header-updateVisible") {
            before { param ->
                if (retiring || !isFeatureActive()) return@before
                guarded {
                    if (isControlCenterSuppressed()) {
                        param.args[0] = null
                        param.args[1] = null
                    }
                }
            }
            after { param ->
                if (retiring || !isFeatureActive()) return@after
                guarded {
                    if (!isControlCenterSuppressed() && isStatusBarSuppressed()) {
                        // Keep layout bounds intact so ControlCenterHeaderExpandController can
                        // still compute pull-down deltas for the expanded privacy chip.
                        (read(param.thisObject, "fakePrivacyContainer") as? View)?.let { fake ->
                            if (fake.visibility == View.VISIBLE) fake.visibility = View.INVISIBLE
                        }
                    }
                }
            }
        } ?: DebugLog.hookSkipped(TAG, "$CC_HEADER#updateCarrierAndPrivacyVisible", "method not found")
    }

    private fun hookControlCenterPrivacyViews() {
        CC_PRIVACY_VIEW.toClassOrNull()?.let { type ->
            HostSelect.method(type) {
                name("onPromptInfoChanged")
                paramCount(2)
            }?.let { method ->
                deoptimize(method)
                method.hook(hookId = "$hookerName:cc-privacy-view-onPromptInfoChanged") {
                    before { param ->
                        if (retiring || !isFeatureActive()) return@before
                        guarded {
                            if (isControlCenterSuppressed()) {
                                param.args[0] = null
                                param.args[1] = null
                            }
                        }
                    }
                }
            } ?: DebugLog.hookSkipped(TAG, "$CC_PRIVACY_VIEW#onPromptInfoChanged", "method not found")
        } ?: DebugLog.hookSkipped(TAG, CC_PRIVACY_VIEW, "not found on host")

        CC_FAKE_PRIVACY_VIEW.toClassOrNull()?.let { type ->
            HostSelect.method(type) {
                name("onPromptInfoChanged")
                paramCount(2)
            }?.let { method ->
                deoptimize(method)
                method.hook(hookId = "$hookerName:cc-fake-privacy-view-onPromptInfoChanged") {
                    before { param ->
                        if (retiring || !isFeatureActive()) return@before
                        guarded {
                            if (isControlCenterSuppressed()) {
                                param.args[0] = null
                                param.args[1] = null
                            }
                        }
                    }
                    after { param ->
                        if (retiring || !isFeatureActive()) return@after
                        guarded {
                            if (isControlCenterSuppressed() || !isStatusBarSuppressed()) return@guarded
                            val view = param.thisObject as? View ?: return@guarded
                            // Only hide the collapsed status-bar dot; normal_flip_privacy_container
                            // is the real Control Center privacy indicator on Flip outer screens.
                            if (view.id == id(view, "normal_fake_privacy_container") &&
                                view.visibility == View.VISIBLE
                            ) {
                                view.visibility = View.INVISIBLE
                            }
                        }
                    }
                }
            } ?: DebugLog.hookSkipped(TAG, "$CC_FAKE_PRIVACY_VIEW#onPromptInfoChanged", "method not found")
        } ?: DebugLog.hookSkipped(TAG, CC_FAKE_PRIVACY_VIEW, "not found on host")
    }

    private fun hookQsHeader() {
        val type = QS_HEADER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, QS_HEADER, "not found on host")
            return
        }
        val method = HostSelect.method(type) {
            name("onPromptInfoChanged")
            paramCount(2)
        } ?: run {
            DebugLog.hookSkipped(TAG, "$QS_HEADER#onPromptInfoChanged", "method not found")
            return
        }
        deoptimize(method)
        method.hook(hookId = "$hookerName:qs-header-onPromptInfoChanged") {
            before { param ->
                if (retiring || !isFeatureActive()) return@before
                guarded {
                    if (isControlCenterSuppressed()) {
                        param.args[0] = null
                        param.args[1] = null
                    }
                }
            }
        }
    }

    private fun hookHistoryTracker() {
        val type = HISTORY_TRACKER.toClassOrNull() ?: return
        type.declaredMethods
            .filter { it.name == "upsertActiveItem" || it.name == "removeExpiredItems" }
            .forEach { method ->
                deoptimize(method)
                method.hook(hookId = "$hookerName:history-${method.name}") {
                    after {
                        if (retiring || !isFeatureActive()) return@after
                        if (excludedApps.isEmpty() ||
                            PrivacyIndicatorPolicy.normalizeMode(mode) == PrivacyIndicatorPolicy.MODE_CONTROL_CENTER_ONLY
                        ) {
                            return@after
                        }
                        guarded {
                            val controller = resolvePrivacyController() ?: return@guarded
                            val suppressed = isStatusBarSuppressed(controller)
                            if (suppressed != lastStatusBarSuppressed) {
                                reapplyController(controller)
                            }
                        }
                    }
                }
            }
    }

    private fun activePackages(controller: Any): Set<String> {
        val result = LinkedHashSet<String>()
        (read(controller, "mPromptInfo")?.let { read(it, "mPackageName") } as? String)
            ?.trim()?.takeIf { it.isNotEmpty() }?.let(result::add)
        val history = read(controller, "mHistoryTracker")?.let { read(it, "privacyHistory") as? List<*> }
        val nativeItems = (read(controller, "mPrivacyItems") as? List<*>).orEmpty()
        if (history != null) {
            history.forEach { state ->
                if (state != null && read(state, "isBeingCalled") == true) {
                    read(state, "item")?.let { itemPackage(it) }?.let(result::add)
                }
            }
            nativeItems.forEach { item ->
                if (item != null &&
                    (read(item, "privacyType") as? Enum<*>)?.name == "TYPE_MEDIA_PROJECTION" &&
                    read(item, "paused") != true
                ) {
                    itemPackage(item)?.let(result::add)
                }
            }
        } else {
            nativeItems.forEach { item ->
                if (item != null && read(item, "paused") != true) {
                    itemPackage(item)?.let(result::add)
                }
            }
        }
        return result
    }

    private fun itemPackage(item: Any): String? {
        val application = read(item, "application") ?: return null
        return (read(application, "packageName") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun clearContainerView(container: LinearLayout, childIdName: String, hide: Boolean) {
        val childId = id(container, childIdName)
        if (childId == 0) return
        val child = container.findViewById<View>(childId) ?: return
        (child as? ViewGroup)?.removeAllViews()
        if (hide) child.visibility = View.GONE
    }

    private fun setChildVisibility(container: LinearLayout, childIdName: String, visibility: Int) {
        val childId = id(container, childIdName)
        if (childId == 0) return
        val child = container.findViewById<View>(childId) ?: return
        if (child.visibility != visibility) child.visibility = visibility
    }

    private fun resolvePrivacyController(): Any? {
        if (dependency == null) dependency = dependencyClass?.let { field(it, "sDependency")?.get(null) }
        return privacyController?.get() ?: runCatching {
            val type = controllerClass ?: return@runCatching null
            dependency?.let { dependencyGet?.invoke(it, type) }
        }.getOrNull()?.also { privacyController = WeakReference(it) }
    }

    private fun reapplyLivingController() {
        val controller = resolvePrivacyController() ?: return
        reapplyController(controller)
    }

    private fun reapplyController(controller: Any) {
        if (reapplying) return
        reapplying = true
        try {
            guarded {
                lastStatusBarSuppressed = if (!retiring && isFeatureActive()) {
                    isStatusBarSuppressed(controller)
                } else {
                    null
                }
                invoke(controller, "updatePrompt")
                invoke(controller, "updateDotVisibility")
            }
        } finally {
            reapplying = false
        }
    }

    override fun onPrepareHotReload() {
        retiring = true
        HostAccess.onMain {
            resolvePrivacyController()?.let(::reapplyController)
            privacyController = null
            dependency = null
            dependencyClass = null
            dependencyGet = null
            controllerClass = null
            lastStatusBarSuppressed = null
        }
    }

    private fun id(view: View, name: String): Int =
        ResourceLookup.identifier(view.resources, name, "id", view.context.packageName)

    private fun field(type: Class<*>, name: String): Field? = HostAccess.field(type, name)

    private fun read(owner: Any, name: String): Any? = field(owner.javaClass, name)?.get(owner)

    private fun setField(owner: Any, name: String, value: Any?) {
        field(owner.javaClass, name)?.set(owner, value)
    }

    private fun invoke(owner: Any, name: String): Any? =
        HostAccess.cached(owner.javaClass, "declared-hierarchy-noargs:$name", Method::class.java) {
            generateSequence(owner.javaClass) { it.superclass }.mapNotNull {
                HostAccess.declaredMethod(it, name, accessible = true)
            }.firstOrNull()
        }?.invoke(owner)

    private inline fun guarded(action: () -> Unit) {
        runCatching(action).onFailure { DebugLog.w(TAG, "privacy indicator boundary", it) }
    }
}
