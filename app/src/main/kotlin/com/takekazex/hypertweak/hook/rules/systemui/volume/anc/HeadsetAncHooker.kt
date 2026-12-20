package com.takekazex.hypertweak.hook.rules.systemui.volume.anc

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.DynamicHooker
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.hook.base.HostViews
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.rules.systemui.volume.app.AppVolumeHost
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.PlatformLevel
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/**
 * AirPods 4-mode noise-control button in the HyperOS hardware-key volume dialog
 * (OS4 `miui.systemui.plugin`). Attached only from `SystemUIPluginHooker`.
 */
class HeadsetAncHooker : DynamicHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingEnabled

    private val settingEnabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_VOLUME_HEADSET_ANC, false)
    }

    @Volatile internal var enabled = false
        private set
    internal var anc: HeadsetAncController? by generationState { null }
        private set
    private var ancRegistration: AutoCloseable? by generationState { null }
    private var host: AppVolumeHost? by generationState { null }
    private var controllerType: Class<*>? by generationState { null }
    private val panels = generationMainResource(WeakHashMap<Any, HeadsetAncPanel>()) { map ->
        map.values.toList().forEach { panel ->
            runCatching { panel.detach() }.onFailure { DebugLog.w(TAG, "panel detach failed", it) }
        }
        map.clear()
    }
    private val main = generationMainHandler()
    private val worker = generationWorker("HT-HeadsetAnc")

    override fun onHook() {
        enabled = settingEnabled
        if (!PlatformLevel.isOs4) {
            DebugLog.hookSkippedDebug(TAG, "volume dialog ANC", "not OS4")
            return
        }
        val type = CONTROLLER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, CONTROLLER, "class not found")
            return
        }
        fun method(name: String, vararg parameters: Class<*>): Method? = type.declaredMethods.singleOrNull {
            it.name == name && !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                it.parameterTypes.contentEquals(parameters)
        }
        val z = Boolean::class.javaPrimitiveType!!
        val i = Int::class.javaPrimitiveType!!
        val initPanel = method("initPanelView")
        val show = method("showVolumePanelH", i)
        val expand = method("updateExpandedH", z, z, z)
        val destroy = method("destroy")
        val config = method("onConfigChanged", i)
        val material = method("onMaterialModeChanged")
        val timeout = method("rescheduleTimeoutH")
        // Called with true from showVolumePanelH and false from dismissVolumePanel.
        val visible = method("notifyVisibleChanged", z)
        val fields = listOf(
            "mVolumeView", "mVolumeContainerView", "mRingerModeLayout", "mContext",
            "mVolumeContentView", "mTempColumnContainer", "mSuperVolumeBg", "mHandler",
            "mExpanded", "mNeedShowDialog", "isControlCenterPanel",
        ).all { HostAccess.declaredField(type, it, accessible = true) != null }
        if (initPanel == null || show == null || expand == null || destroy == null || config == null ||
            material == null || timeout == null || visible == null || !fields) {
            DebugLog.hookSkipped(TAG, "$CONTROLLER contract",
                "init=${initPanel != null} show=${show != null} expand=${expand != null} destroy=${destroy != null} " +
                    "config=${config != null} material=${material != null} timeout=${timeout != null} " +
                    "visible=${visible != null} fields=$fields")
            return
        }
        val resolvedHost = AppVolumeHost.resolve(classLoader) ?: return
        host = resolvedHost
        controllerType = type

        initPanel.hook { after { param -> onController(param.thisObject) { it.attach(); it.sync() } } }
        show.hook { before { param -> onController(param.thisObject) { it.onShow() } } }
        visible.hook {
            after { param ->
                HookFailurePolicy.open(TAG, "notifyVisibleChanged", Unit) {
                    if (param.thisObject in panels) anc?.onDialogVisible(param.args[0] as Boolean)
                }
            }
        }
        hookShowTarget()
        hookTimeout(type)
        expand.hook {
            before { param -> if (param.args[0] == true) panels[param.thisObject]?.hide() }
            after { param -> panels[param.thisObject]?.sync() }
        }
        config.hook { after { param -> panels[param.thisObject]?.applyHostStyle() } }
        material.hook { after { param -> panels[param.thisObject]?.applyHostStyle() } }
        destroy.hook {
            before { param ->
                HookFailurePolicy.open(TAG, "destroy", Unit) { panels.remove(param.thisObject)?.detach() }
            }
        }
        hostRecovery(HostRecoveryPhase.PRESENTATION) { scope -> HostAccess.onMain { recover(scope.views) } }
        DebugLog.d(TAG, "hooked ${type.simpleName} enabled=$enabled")
    }

    fun refreshSettings() = HostAccess.onMain {
        enabled = settingEnabled
        if (!enabled) teardown() else recover(HostViews.all())
        panels.values.forEach { it.onSettingsChanged() }
        DebugLog.i(TAG, "settings applied enabled=$enabled panels=${panels.size}")
    }

    private fun hookShowTarget() {
        val type = MOTION.toClassOrNull()
        val target = type?.declaredMethods?.singleOrNull {
            it.name == "getShowX" && !Modifier.isStatic(it.modifiers) &&
                it.returnType == Int::class.javaPrimitiveType && it.parameterTypes.isEmpty()
        } ?: run {
            DebugLog.hookSkipped(TAG, "$MOTION#getShowX", "signature not found")
            return
        }
        target.hook {
            after { param ->
                val result = param.result as? Int ?: return@after
                val offset = HookFailurePolicy.open(TAG, "getShowX", 0) {
                    if (!enabled) 0 else panels.values.sumOf { it.showXOffset(param.thisObject) }
                }
                if (offset != 0) param.result = result - offset
            }
        }
    }

    private fun hookTimeout(type: Class<*>) {
        val target = type.declaredMethods.singleOrNull {
            it.name == "computeTimeoutH" && !Modifier.isStatic(it.modifiers) &&
                it.returnType == Int::class.javaPrimitiveType && it.parameterTypes.isEmpty()
        } ?: run {
            DebugLog.hookSkipped(TAG, "$CONTROLLER#computeTimeoutH", "signature not found")
            return
        }
        target.hook {
            after { param ->
                val result = param.result as? Int ?: return@after
                val keepOpen = HookFailurePolicy.open(TAG, "computeTimeoutH", false) {
                    enabled && panels[param.thisObject]?.keepOpen == true
                }
                if (keepOpen && result < EXPANDED_TIMEOUT_MS) {
                    param.result = EXPANDED_TIMEOUT_MS
                }
            }
        }
    }

    override fun onPrepareHotReload() {
        HostAccess.onMain { teardown() }
    }

    private fun onController(controller: Any, action: (HeadsetAncPanel) -> Unit) {
        HookFailurePolicy.open(TAG, "volume dialog", Unit) { panel(controller)?.let(action) }
    }

    private fun panel(controller: Any): HeadsetAncPanel? {
        if (!enabled || generationRetired) return null
        val host = host ?: return null
        if (!ensureController(controller)) return null
        return panels.getOrPut(controller) { HeadsetAncPanel(this, controller, host) }
    }

    private fun ensureController(controller: Any): Boolean {
        if (anc != null) return true
        val context = HostAccess.readDeclared(controller, "mContext") as? Context ?: return false
        val created = HeadsetAncController(context, worker, main) {
            panels.values.forEach { it.onAncChanged() }
        }
        var stop: (() -> Unit)? = null
        ancRegistration = generationRegistration(register = { stop = created.start() }, unregister = { stop?.invoke() })
        anc = created
        return true
    }

    private fun teardown() {
        panels.values.toList().forEach { panel ->
            runCatching { panel.detach() }.onFailure { DebugLog.w(TAG, "panel detach failed", it) }
        }
        panels.clear()
        runCatching { ancRegistration?.close() }.onFailure { DebugLog.w(TAG, "ANC controller release failed", it) }
        ancRegistration = null
        anc = null
        HostViews.all().filterIsInstance<ViewGroup>().forEach(HeadsetAncPanel::removeStale)
    }

    private fun recover(views: List<View>) {
        if (!enabled) return
        val type = controllerType ?: return
        views.filterIsInstance<SeekBar>().forEach { slider ->
            runCatching {
                val listener = HostAccess.declaredField(SeekBar::class.java, "mOnSeekBarChangeListener", accessible = true)
                    ?.get(slider) ?: return@runCatching
                val field = HostAccess.cached(listener.javaClass, "headsetAnc.listenerOwner", Field::class.java) {
                    listener.javaClass.declaredFields.singleOrNull { it.type == type && !Modifier.isStatic(it.modifiers) }
                        ?.apply { isAccessible = true }
                } ?: return@runCatching
                val controller = field.get(listener) ?: return@runCatching
                if (controller !in panels) panel(controller)?.let { it.attach(); it.sync() }
            }.onFailure { DebugLog.w(TAG, "Cannot recover volume dialog", it) }
        }
    }

    private companion object {
        const val TAG = "HeadsetAnc"
        const val CONTROLLER = "com.android.systemui.miui.volume.VolumePanelViewController"
        const val MOTION = "com.android.systemui.miui.volume.MiuiVolumeDialogMotion"
        const val EXPANDED_TIMEOUT_MS = 8000
    }
}
