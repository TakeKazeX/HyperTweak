package com.takekazex.hypertweak.hook.rules.systemui

import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.rules.systemui.controlcenter.ControlCenterLayoutHooker
import com.takekazex.hypertweak.hook.rules.systemui.controlcenter.ControlCenterEditButtonHooker
import com.takekazex.hypertweak.hook.rules.systemui.controlcenter.ControlCenterExtraDimIconHooker
import com.takekazex.hypertweak.hook.rules.systemui.controlcenter.ControlCenterSecurityFooterHooker
import com.takekazex.hypertweak.hook.rules.systemui.controlcenter.ControlCenterSuperIslandHooker
import com.takekazex.hypertweak.hook.rules.systemui.controlcenter.ControlCenterVolumeKeyHooker
import com.takekazex.hypertweak.hook.rules.systemui.controlcenter.DeviceCenterSingleRowHooker
import com.takekazex.hypertweak.hook.rules.systemui.controlcenter.TileStateMessageHooker
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import com.takekazex.hypertweak.hook.rules.systemui.island.ThreeIslandHooker
import com.takekazex.hypertweak.hook.rules.systemui.island.IslandTimeFontHooker
import com.takekazex.hypertweak.hook.rules.systemui.island.LiveUpdateIconHooker
import com.takekazex.hypertweak.hook.rules.systemui.island.IslandPullDownHooker
import com.takekazex.hypertweak.hook.rules.systemui.island.IslandLottieResumeHooker
import com.takekazex.hypertweak.hook.rules.systemui.island.flashlight.IslandFlashlightHooker
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.runtime.reload.HotReloadPluginState
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.rules.systemui.aod.AodStatusIconHooker
import com.takekazex.hypertweak.hook.rules.systemui.slider.SliderPercentageHooker
import com.takekazex.hypertweak.hook.rules.systemui.slider.ControlCenterCornerHooker
import com.takekazex.hypertweak.hook.rules.systemui.controlcenter.ControlCenterCardResizeHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import java.util.concurrent.ConcurrentHashMap
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.hook.base.HookSessionRegistry
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.CompatibleMethodResolver
import com.takekazex.hypertweak.hook.rules.systemui.media.MediaPlayerDeviceIconHooker
import com.takekazex.hypertweak.hook.rules.systemui.media.MediaSuperIslandWhitelistHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.DownloadFocusAuthPluginHooker
import com.takekazex.hypertweak.hook.rules.systemui.volume.anc.HeadsetAncHooker
import com.takekazex.hypertweak.hook.rules.systemui.volume.app.AppVolumeHooker
import com.takekazex.hypertweak.util.ignoreFailure

object SystemUIPluginHooker : StaticHooker() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingCcEditEnabled by hookSetting(false) { Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_EDIT_ENABLED, false) }
    private val settingCcResizeEnabled by hookSetting(false) { Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_RESIZE_ENABLED, false) }
    private val settingMediaCardHideDeviceSwitch by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_MEDIA_CARD_HIDE_DEVICE_SWITCH, false)
    }
    private val settingDeviceCenterSingleRow by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_DEVICE_CENTER_SINGLE_ROW, false)
    }
    private val settingAppVolume by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_VOLUME_APP_VOLUME, false)
    }
    private val settingHeadsetAnc by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_VOLUME_HEADSET_ANC, false)
    }
    private val settingSliderPercentEnabled by hookSetting(false) {
        com.takekazex.hypertweak.settings.contract.SliderPercentagePolicy.read(
            Preferences::getBoolean, Preferences::getInt
        ).display != 0
    }
    private val settingCcCornerEnabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_CORNER_ENABLED, false)
    }
    private val settingCcExtraDimIconFix by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_EXTRA_DIM_ICON_FIX, false)
    }

    private data class PluginHookSession(
        var sliderPercentHooker: SliderPercentageHooker? = null,
        var cornerHooker: ControlCenterCornerHooker? = null,
        val volumeKeyHooker: ControlCenterVolumeKeyHooker,
        val tileMessageHooker: TileStateMessageHooker,
        val editButtonHooker: ControlCenterEditButtonHooker,
        val securityFooterHooker: ControlCenterSecurityFooterHooker,
        val superIslandHooker: ControlCenterSuperIslandHooker,
        val threeIslandHooker: ThreeIslandHooker,
        val liveUpdateIconHooker: LiveUpdateIconHooker,
        val timeFontHooker: IslandTimeFontHooker,
        val pullDownHooker: IslandPullDownHooker,
        val lottieResumeHooker: IslandLottieResumeHooker,
        val flashlightHooker: IslandFlashlightHooker,
        var layoutHooker: ControlCenterLayoutHooker? = null,
        var cardResizeHooker: ControlCenterCardResizeHooker? = null,
        var mediaDeviceIconHooker: MediaPlayerDeviceIconHooker? = null,
        var deviceCenterSingleRowHooker: DeviceCenterSingleRowHooker? = null,
        var appVolumeHooker: AppVolumeHooker? = null,
        var headsetAncHooker: HeadsetAncHooker? = null,
        var extraDimIconHooker: ControlCenterExtraDimIconHooker? = null,
        val mediaSuperIslandWhitelistHooker: MediaSuperIslandWhitelistHooker,
        /** The plugin's own loader; optional sub-hookers attach with the same one. */
        val classLoader: ClassLoader,
        val appContext: Context? = null,
        val pluginApkPath: String = "",
    ) {
        fun attachSliderPercent(hooker: SliderPercentageHooker?) { sliderPercentHooker = hooker }
        fun attachCorner(hooker: ControlCenterCornerHooker?) { cornerHooker = hooker }
        fun attachLayout(hooker: ControlCenterLayoutHooker?) { layoutHooker = hooker }
        fun attachCardResize(hooker: ControlCenterCardResizeHooker?) { cardResizeHooker = hooker }
        fun attachMediaDeviceIcon(hooker: MediaPlayerDeviceIconHooker?) { mediaDeviceIconHooker = hooker }
        fun attachDeviceCenterSingleRow(hooker: DeviceCenterSingleRowHooker?) { deviceCenterSingleRowHooker = hooker }
        fun attachAppVolume(hooker: AppVolumeHooker?) { appVolumeHooker = hooker }
        fun attachHeadsetAnc(hooker: HeadsetAncHooker?) { headsetAncHooker = hooker }
        fun attachExtraDimIcon(hooker: ControlCenterExtraDimIconHooker?) { extraDimIconHooker = hooker }
    }

    private data class AodPluginSession(
        val state: HotReloadPluginState,
        val hooker: AodStatusIconHooker
    )

    private val activeSessions = HookSessionRegistry<HotReloadPluginState, PluginHookSession>()
    private val activeAodSessions = ConcurrentHashMap<Any, AodPluginSession>()

    /** Settings change policies, not host contracts. Keep hooks and their live owners in place. */
    fun reloadIslandSettings(): Boolean {
        activeSessions.sessions().forEach { session ->
            session.threeIslandHooker.refreshSettings()
            session.superIslandHooker.refreshSettings()
            session.liveUpdateIconHooker.refreshSettings()
            session.pullDownHooker.refreshSettings()
            session.flashlightHooker.refreshSettings()
            session.timeFontHooker.restoreIslandOwners(session.threeIslandHooker.snapshotOwners())
        }
        // A plugin arriving later attaches directly against the current committed snapshot.
        return true
    }

    /**
     * Applies an accepted AOD snapshot to every living AOD plugin session. Sessions keep their
     * parent-owned hooks, so this never recreates a hooker or rescans the plugin APK.
     */
    fun reloadAodSettings(): Boolean {
        activeAodSessions.values.forEach { session ->
            runCatching { session.hooker.refreshSettings() }
                .onFailure { DebugLog.w("SystemUIPlugin", "AOD plugin refresh failed", it) }
        }
        return true
    }

    /**
     * Applies accepted control-center plugin settings (slider percentage, corner radius, editor,
     * resize). A session's sub-hookers are attached for the session lifetime, so this only
     * refreshes their policies; nothing is recreated and the parent keeps handle ownership.
     * A sub-hooker that was chosen at session creation is attached here on the first enable.
     */
    fun reloadControlCenterSettings(): Boolean {
        activeSessions.sessions().forEach { session ->
            runCatching {
                session.tileMessageHooker.refreshSettings()
                session.editButtonHooker.refreshSettings()
                session.securityFooterHooker.refreshSettings()
            }.onFailure { DebugLog.w("SystemUIPlugin", "control-center settings refresh failed", it) }
            // Optional sub-hookers are attached on the first enable, then refresh in place. The
            // attach happens before the refresh so a freshly attached hooker also sees the
            // committed value for the surfaces that are already on screen.
            runCatching { ensureOptionalHookers(session) }
                .onFailure { DebugLog.w("SystemUIPlugin", "optional plugin hooks attach failed", it) }
            listOf(session.sliderPercentHooker, session.cornerHooker,
                session.layoutHooker, session.cardResizeHooker, session.mediaDeviceIconHooker,
                session.deviceCenterSingleRowHooker, session.appVolumeHooker, session.headsetAncHooker, session.extraDimIconHooker)
                .filterNotNull()
                .forEach { hooker ->
                    runCatching {
                        when (hooker) {
                            is SliderPercentageHooker -> hooker.refreshSettings()
                            is ControlCenterCornerHooker -> hooker.refreshSettings()
                            is ControlCenterLayoutHooker -> hooker.refreshSettings()
                            is ControlCenterCardResizeHooker -> hooker.refreshSettings()
                            is MediaPlayerDeviceIconHooker -> hooker.refreshSettings()
                            is DeviceCenterSingleRowHooker -> hooker.refreshSettings()
                            is AppVolumeHooker -> hooker.refreshSettings()
                            is HeadsetAncHooker -> hooker.refreshSettings()
                            is ControlCenterExtraDimIconHooker -> hooker.refreshSettings()
                        }
                    }.onFailure { DebugLog.w("SystemUIPlugin", "optional plugin hook refresh failed", it) }
                }
        }
        return true
    }

    /** Attaches an optional sub-hooker the first time its switch is on; the switch alone skips it. */
    private fun ensureOptionalHookers(session: PluginHookSession) {
        val edit = settingCcEditEnabled
        val resize = settingCcResizeEnabled
        val deviceIcon = settingMediaCardHideDeviceSwitch
        val deviceRow = settingDeviceCenterSingleRow
        val appVolume = settingAppVolume
        val headsetAnc = settingHeadsetAnc
        val loader = session.classLoader
        // The panel layout serves both the editor order and the sizes.
        if ((edit || resize) && session.layoutHooker == null) {
            val hooker = ControlCenterLayoutHooker()
            runCatching { attach(hooker, loader) }.onSuccess { session.attachLayout(hooker) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach control-center layout hook", it) }
        }
        if (resize && session.cardResizeHooker == null) {
            val hooker = ControlCenterCardResizeHooker()
            runCatching { attach(hooker, loader) }.onSuccess { session.attachCardResize(hooker) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach card-resize plugin hook", it) }
        }
        if (deviceIcon && session.mediaDeviceIconHooker == null) {
            val hooker = MediaPlayerDeviceIconHooker()
            runCatching { attach(hooker, loader) }.onSuccess { session.attachMediaDeviceIcon(hooker) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach media-device-icon plugin hook", it) }
        }
        if (deviceRow && session.deviceCenterSingleRowHooker == null) {
            val hooker = DeviceCenterSingleRowHooker()
            runCatching { attach(hooker, loader) }.onSuccess { session.attachDeviceCenterSingleRow(hooker) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach device-center single-row hook", it) }
        }
        if (settingSliderPercentEnabled && session.sliderPercentHooker == null) {
            val hooker = SliderPercentageHooker()
            runCatching { attach(hooker, loader) }.onSuccess { session.attachSliderPercent(hooker) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach slider-percent plugin hook", it) }
        }
        if (settingCcCornerEnabled && session.cornerHooker == null) {
            val hooker = if (session.appContext != null && session.pluginApkPath.isNotEmpty()) {
                ControlCenterCornerHooker(session.appContext, session.pluginApkPath)
            } else {
                ControlCenterCornerHooker()
            }
            runCatching { attach(hooker, loader) }.onSuccess { session.attachCorner(hooker) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach corner plugin hook", it) }
        }
        if (appVolume && session.appVolumeHooker == null) {
            val hooker = AppVolumeHooker()
            runCatching { attach(hooker, loader) }.onSuccess { session.attachAppVolume(hooker) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach app volume hook", it) }
        }
        if (headsetAnc && session.headsetAncHooker == null) {
            val hooker = HeadsetAncHooker()
            runCatching { attach(hooker, loader) }.onSuccess { session.attachHeadsetAnc(hooker) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach headset ANC hook", it) }
        }
        if (settingCcExtraDimIconFix && session.extraDimIconHooker == null) {
            val hooker = ControlCenterExtraDimIconHooker()
            runCatching { attach(hooker, loader) }.onSuccess { session.attachExtraDimIcon(hooker) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach extra-dim icon hook", it) }
        }
    }

    override fun saveHotReloadState(): Any = activeSessions.bindings().map { (owner, session) ->
        listOf(owner, session.threeIslandHooker.snapshotOwners(), session.superIslandHooker.snapshotControllers(),
            session.liveUpdateIconHooker.snapshotHolders(), session.timeFontHooker.snapshotHolders(),
            session.tileMessageHooker.snapshotSlots(), session.layoutHooker?.saveHotReloadState(),
            session.cardResizeHooker?.saveHotReloadState(), session.flashlightHooker.snapshotController(),
            session.deviceCenterSingleRowHooker?.saveHotReloadState(), session.appVolumeHooker?.let { true },
            session.editButtonHooker.saveHotReloadState(), session.securityFooterHooker.saveHotReloadState(),
            session.extraDimIconHooker?.saveHotReloadState(), session.headsetAncHooker?.let { true })
    }

    override fun restoreHotReloadState(state: Any?) {
        (state as? List<*>)?.forEach { item ->
            val entry = item as? List<*> ?: return@forEach
            val session = activeSessions[entry.firstOrNull()] ?: return@forEach
            session.threeIslandHooker.restoreOwners((entry.getOrNull(1) as? List<*>)?.filterNotNull().orEmpty())
            session.superIslandHooker.restoreControllers((entry.getOrNull(2) as? List<*>)?.filterNotNull().orEmpty())
            session.liveUpdateIconHooker.restoreHolders((entry.getOrNull(3) as? List<*>)?.filterNotNull().orEmpty())
            session.timeFontHooker.restoreHolders((entry.getOrNull(4) as? List<*>)?.filterNotNull().orEmpty())
            session.tileMessageHooker.restoreSlots(entry.getOrNull(5) as? List<*> ?: emptyList<Any>())
            if (entry.getOrNull(7) != null && session.cardResizeHooker == null) {
                val hooker = ControlCenterCardResizeHooker()
                attach(hooker, session.classLoader)
                session.attachCardResize(hooker)
            }
            // An older build saved no layout state when only the sizes were on.
            if ((entry.getOrNull(6) != null || settingCcEditEnabled || settingCcResizeEnabled) && session.layoutHooker == null) {
                val hooker = ControlCenterLayoutHooker()
                attach(hooker, session.classLoader)
                session.attachLayout(hooker)
            }
            session.layoutHooker?.restoreHotReloadState(entry.getOrNull(6))
            session.cardResizeHooker?.restoreHotReloadState(entry.getOrNull(7))
            session.timeFontHooker.restoreIslandOwners((entry.getOrNull(1) as? List<*>)?.filterNotNull().orEmpty())
            session.flashlightHooker.restoreController((entry.getOrNull(8) as? List<*>)?.filterNotNull().orEmpty())
            if (entry.getOrNull(9) != null && session.deviceCenterSingleRowHooker == null) {
                val hooker = DeviceCenterSingleRowHooker()
                attach(hooker, session.classLoader)
                session.attachDeviceCenterSingleRow(hooker)
            }
            session.deviceCenterSingleRowHooker?.restoreHotReloadState(entry.getOrNull(9))
            session.editButtonHooker.restoreHotReloadState(entry.getOrNull(11))
            session.securityFooterHooker.restoreHotReloadState(entry.getOrNull(12))
            if (entry.getOrNull(10) == true && session.appVolumeHooker == null) {
                val hooker = AppVolumeHooker()
                attach(hooker, session.classLoader)
                session.attachAppVolume(hooker)
            }
            if (entry.getOrNull(14) == true && session.headsetAncHooker == null) {
                val hooker = HeadsetAncHooker()
                attach(hooker, session.classLoader)
                session.attachHeadsetAnc(hooker)
            }
            if ((entry.getOrNull(13) != null || settingCcExtraDimIconFix) && session.extraDimIconHooker == null) {
                val hooker = ControlCenterExtraDimIconHooker()
                attach(hooker, session.classLoader)
                session.attachExtraDimIcon(hooker)
            }
            session.extraDimIconHooker?.restoreHotReloadState(entry.getOrNull(13))
        }
    }

    override fun onPrepareHotReload() {
        activeSessions.clear()
        activeAodSessions.clear()
    }

    override fun onHook() {
        // Optional hookers are also attached by ensureOptionalHookers on a live first enable.
        val clzPluginInstance = "com.android.systemui.shared.plugins.PluginInstance".toClassOrNull()
        if (clzPluginInstance == null) {
            DebugLog.hookSkipped("SystemUIPlugin", "PluginInstance", "class not found")
            return
        }

        // Hook loadPlugin() to capture the plugin ClassLoader after loading
        CompatibleMethodResolver.find(clzPluginInstance, "loadPlugin", parameterTypes = emptyList())?.let { method ->
            method.hook {
                after { param ->
                    HookFailurePolicy.open("SystemUIPlugin", "loadPlugin", Unit) {
                        val pluginInstance = param.thisObject
                        // OS4 renamed the PluginInstance fields from m-prefixed private to public
                        // short names; accept both so one hooker covers both plugin generations.
                        val componentName = readPluginField(pluginInstance, "componentName") as? ComponentName

                        DebugLog.d("SystemUIPlugin", "loadPlugin component=$componentName")
                        if (componentName != null &&
                            (isControlCenterPlugin(componentName) || isAodPlugin(componentName))) {
                            attachPluginHooker(pluginInstance, componentName)
                        }
                    }
                }
            }
        } ?: run {
            DebugLog.hookSkipped("SystemUIPlugin", "PluginInstance#loadPlugin", "method not found")
        }

        // Hook unloadPlugin() to release hooks and prevent leaks when plugin is unloaded
        CompatibleMethodResolver.find(clzPluginInstance, "unloadPlugin", parameterTypes = emptyList())?.let { method ->
            method.hook {
                before { param ->
                    HookFailurePolicy.open("SystemUIPlugin", "unloadPlugin", Unit) {
                        val pluginInstance = param.thisObject
                        activeAodSessions.remove(pluginInstance)?.let { session ->
                            ignoreFailure { session.hooker.prepareForHotReload() }
                            detach(session.hooker)
                        }
                        val session = activeSessions.release(pluginInstance)
                        if (session != null) {
                            session.sliderPercentHooker?.let { slider ->
                                ignoreFailure { slider.prepareForHotReload() }
                                detach(slider)
                            }
                            session.cornerHooker?.let { corner ->
                                ignoreFailure { corner.prepareForHotReload() }
                                detach(corner)
                            }
                            session.layoutHooker?.let { layout ->
                                ignoreFailure { layout.prepareForHotReload() }
                                detach(layout)
                            }
                            session.cardResizeHooker?.let { resize ->
                                ignoreFailure { resize.prepareForHotReload() }
                                detach(resize)
                            }
                            session.mediaDeviceIconHooker?.let { deviceIcon ->
                                ignoreFailure { deviceIcon.prepareForHotReload() }
                                detach(deviceIcon)
                            }
                            session.deviceCenterSingleRowHooker?.let { deviceRow ->
                                ignoreFailure { deviceRow.prepareForHotReload() }
                                detach(deviceRow)
                            }
                            session.appVolumeHooker?.let { appVolume ->
                                ignoreFailure { appVolume.prepareForHotReload() }
                                detach(appVolume)
                            }
                            session.headsetAncHooker?.let { headsetAnc ->
                                runCatching { headsetAnc.prepareForHotReload() }
                                    .onFailure { DebugLog.w("SystemUIPlugin", "headset ANC retirement failed", it) }
                                detach(headsetAnc)
                            }
                            session.extraDimIconHooker?.let { extraDim ->
                                runCatching { extraDim.prepareForHotReload() }
                                    .onFailure { DebugLog.w("SystemUIPlugin", "extra-dim retirement failed", it) }
                                detach(extraDim)
                            }
                            session.mediaSuperIslandWhitelistHooker.let { mediaWhitelist ->
                                ignoreFailure { mediaWhitelist.prepareForHotReload() }
                                detach(mediaWhitelist)
                            }
                            ignoreFailure { session.threeIslandHooker.prepareForHotReload() }
                            detach(session.threeIslandHooker)
                            ignoreFailure { session.liveUpdateIconHooker.prepareForHotReload() }
                            detach(session.liveUpdateIconHooker)
                            ignoreFailure { session.timeFontHooker.prepareForHotReload() }
                            detach(session.timeFontHooker)
                            ignoreFailure { session.pullDownHooker.prepareForHotReload() }
                            detach(session.pullDownHooker)
                            ignoreFailure { session.lottieResumeHooker.prepareForHotReload() }
                            detach(session.lottieResumeHooker)
                            ignoreFailure { session.flashlightHooker.prepareForHotReload() }
                            detach(session.flashlightHooker)
                            ignoreFailure { session.superIslandHooker.prepareForHotReload() }
                            detach(session.superIslandHooker)
                            ignoreFailure { session.volumeKeyHooker.prepareForHotReload() }
                            detach(session.volumeKeyHooker)
                            ignoreFailure { session.tileMessageHooker.prepareForHotReload() }
                            detach(session.tileMessageHooker)
                            ignoreFailure { session.editButtonHooker.prepareForHotReload() }
                            detach(session.editButtonHooker)
                            runCatching { session.securityFooterHooker.prepareForHotReload() }
                                .onFailure { DebugLog.w("SystemUIPlugin", "security-footer retirement failed", it) }
                            detach(session.securityFooterHooker)
                        }
                    }
                }
            }
        } ?: run {
            DebugLog.hookSkipped("SystemUIPlugin", "PluginInstance#unloadPlugin", "method not found")
        }
    }

    fun snapshotHotReloadPlugins(): List<HotReloadPluginState> {
        return activeSessions.states() + activeAodSessions.values.map { it.state }
    }

    fun restoreHotReloadPlugins(states: List<HotReloadPluginState>) {
        states.forEach { state ->
            runCatching {
                if (isAodPlugin(state.componentPackage, state.componentClass)) {
                    attachAodPluginHooker(state)
                } else {
                    attachPluginHooker(state)
                }
            }.onFailure { t ->
                DebugLog.e("SystemUIPlugin", "failed to restore plugin hook ${state.componentPackage}/${state.componentClass}", t)
            }
        }
    }

    private fun attachPluginHooker(pluginInstance: Any, componentName: ComponentName) {
        // OS4 PluginInstance exposes public componentName/pluginFactory/pluginData{plugin, context}
        // fields. OS3 names differ; there the lookup fails closed and the plugin stays native.
        val pluginData = readPluginField(pluginInstance, "pluginData")
        val plugin = pluginData?.let { readPluginField(it, "plugin") }
        val appContext = pluginData?.let { readPluginField(it, "context") as? Context }
        // The loaded plugin object can be a host-side proxy on OS4. Prefer the plugin context's
        // PathClassLoader, which is the loader that actually owns MainPanelAdapter and its nested
        // ItemTouchHelper callback classes.
        val classLoader = (appContext as? ContextWrapper)?.classLoader
            ?: plugin?.javaClass?.classLoader
        DebugLog.d(
            "SystemUIPlugin",
            "SystemUIPluginHooker: loaded component=$componentName " +
                "plugin=${plugin?.javaClass?.name} loader=${classLoader?.javaClass?.name}"
        )
        if (classLoader == null) {
            DebugLog.hookFailed("SystemUIPlugin", "PluginInstance#loadPlugin classLoader", null)
            return
        }
        // Focus notification auth lives in this plugin APK; install the narrow download pass on
        // the loader that is actually being used, independent of plugin-session choices.
        DownloadFocusAuthPluginHooker.hookPluginLoader(classLoader)
        if (isControlCenterPlugin(componentName)) {
            runCatching {
                classLoader.loadClass("miui.systemui.controlcenter.panel.main.recyclerview.MainPanelAdapter")
                DebugLog.d("SystemUIPlugin", "plugin MainPanelAdapter resolved")
            }.onFailure { t ->
                DebugLog.w("SystemUIPlugin", "plugin MainPanelAdapter unresolved", t)
            }
        }

        val pluginFactory = readPluginField(pluginInstance, "pluginFactory")
        val mAppInfo = pluginFactory?.let { readPluginField(it, "pluginAppInfo") as? ApplicationInfo }
        val state = HotReloadPluginState(
            pluginInstance = pluginInstance,
            componentPackage = componentName.packageName,
            componentClass = componentName.className,
            classLoader = classLoader,
            appContext = appContext,
            pluginApkPath = mAppInfo?.sourceDir ?: ""
        )
        if (isAodPlugin(componentName)) attachAodPluginHooker(state)
        else attachPluginHooker(state)
    }

    /** The declared field [name] of [obj], or null when the host shape differs. */
    private fun readPluginField(obj: Any, name: String): Any? = runCatching {
        HostAccess.requireDeclaredField(obj.javaClass, name, accessible = true).get(obj)
    }.getOrNull()

    private fun createPluginSession(state: HotReloadPluginState): PluginHookSession {
        val volumeKeyHooker = ControlCenterVolumeKeyHooker()
        val superIslandHooker = ControlCenterSuperIslandHooker()
        val threeIslandHooker = ThreeIslandHooker(state.pluginApkPath, classLoader)
        val liveUpdateIconHooker = LiveUpdateIconHooker()
        val timeFontHooker = IslandTimeFontHooker()
        val mediaSuperIslandWhitelistHooker = MediaSuperIslandWhitelistHooker()

        // The optional sub-hookers are created only when their switch is already on at session
        // creation; [ensureOptionalHookers] attaches the missing ones on the first live enable.
        return PluginHookSession(
                volumeKeyHooker = volumeKeyHooker,
                tileMessageHooker = TileStateMessageHooker(),
                editButtonHooker = ControlCenterEditButtonHooker(),
                securityFooterHooker = ControlCenterSecurityFooterHooker(),
                superIslandHooker = superIslandHooker,
                threeIslandHooker = threeIslandHooker,
                liveUpdateIconHooker = liveUpdateIconHooker,
                timeFontHooker = timeFontHooker,
                pullDownHooker = IslandPullDownHooker(),
                lottieResumeHooker = IslandLottieResumeHooker(),
                flashlightHooker = IslandFlashlightHooker(),
                mediaSuperIslandWhitelistHooker = mediaSuperIslandWhitelistHooker,
                classLoader = state.classLoader,
                appContext = state.appContext,
                pluginApkPath = state.pluginApkPath,
            ).also { session ->
                if (settingSliderPercentEnabled) {
                    session.sliderPercentHooker = SliderPercentageHooker()
                }
                if (settingCcCornerEnabled) {
                    session.cornerHooker = if (state.appContext != null && state.pluginApkPath.isNotEmpty()) {
                        ControlCenterCornerHooker(state.appContext, state.pluginApkPath)
                    } else {
                        ControlCenterCornerHooker()
                    }
                }
                if (settingCcEditEnabled || settingCcResizeEnabled) {
                    session.layoutHooker = ControlCenterLayoutHooker()
                }
                if (settingCcResizeEnabled) {
                    session.cardResizeHooker = ControlCenterCardResizeHooker()
                }
                if (settingMediaCardHideDeviceSwitch) {
                    session.mediaDeviceIconHooker = MediaPlayerDeviceIconHooker()
                }
                if (settingDeviceCenterSingleRow) {
                    session.deviceCenterSingleRowHooker = DeviceCenterSingleRowHooker()
                }
                if (settingAppVolume) {
                    session.appVolumeHooker = AppVolumeHooker()
                }
                if (settingHeadsetAnc) {
                    session.headsetAncHooker = HeadsetAncHooker()
                }
                if (settingCcExtraDimIconFix) {
                    session.extraDimIconHooker = ControlCenterExtraDimIconHooker()
                }
            }
    }

    private fun attachPluginHooker(state: HotReloadPluginState) {
        val (session, created) = activeSessions.acquire(state.pluginInstance, state.classLoader, state) {
            createPluginSession(state)
        }
        if (!created) {
            DebugLog.d("SystemUIPlugin", "reused plugin hooks loader=${System.identityHashCode(state.classLoader)} component=${state.componentClass}")
            return
        }
        val hooker = session.sliderPercentHooker
        val cornerHooker = session.cornerHooker
        val volumeKeyHooker = session.volumeKeyHooker
        val superIslandHooker = session.superIslandHooker
        val threeIslandHooker = session.threeIslandHooker
        val liveUpdateIconHooker = session.liveUpdateIconHooker
        val timeFontHooker = session.timeFontHooker
        val layoutHooker = session.layoutHooker
        val cardResizeHooker = session.cardResizeHooker
        val mediaDeviceIconHooker = session.mediaDeviceIconHooker
        val deviceCenterSingleRowHooker = session.deviceCenterSingleRowHooker
        val appVolumeHooker = session.appVolumeHooker
        val headsetAncHooker = session.headsetAncHooker
        val extraDimIconHooker = session.extraDimIconHooker
        val mediaSuperIslandWhitelistHooker = session.mediaSuperIslandWhitelistHooker
        val sharedSession = state.pluginApkPath.takeIf(String::isNotBlank)?.let(DexRuntime::beginSession)
        try {
            // Each attach is its own failure boundary: a throw from one hooker's onHook (e.g. a
            // DexKit scan hiccup) must not skip the other — that was silently leaving the corner
            // hooker uninstalled while the session entry suppressed later retries.
            runCatching { attach(threeIslandHooker, state.classLoader) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach three-island scheduler", it) }
            runCatching { attach(timeFontHooker, state.classLoader) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach island timer font", it) }
            runCatching { attach(liveUpdateIconHooker, state.classLoader) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach live-update island icons", it) }
            runCatching { attach(session.pullDownHooker, state.classLoader) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach island pull-down stretch", it) }
            runCatching { attach(session.lottieResumeHooker, state.classLoader) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach island Lottie resume", it) }
            runCatching { attach(session.flashlightHooker, state.classLoader) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach island flashlight panel", it) }
            runCatching { attach(superIslandHooker, state.classLoader) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach Control Center Super Island hook", it) }
            hooker?.let {
                runCatching { attach(it, state.classLoader) }
                    .onFailure { t ->
                        DebugLog.e("SystemUIPlugin", "failed to attach slider-percent plugin hook", t)
                    }
            }
            cornerHooker?.let {
                runCatching { attach(it, state.classLoader) }
                    .onFailure { t ->
                        DebugLog.e("SystemUIPlugin", "failed to attach corner plugin hook", t)
                    }
            }
            runCatching { attach(session.tileMessageHooker, state.classLoader) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach tile-message duration", it) }
            runCatching { attach(session.editButtonHooker, state.classLoader) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach edit-button visibility", it) }
            runCatching { attach(session.securityFooterHooker, state.classLoader) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach security-footer visibility", it) }
            runCatching { attach(volumeKeyHooker, state.classLoader) }
                .onFailure { DebugLog.e("SystemUIPlugin", "failed to attach volume-key plugin hook", it) }
            if (layoutHooker != null) {
                runCatching { attach(layoutHooker, state.classLoader) }
                    .onFailure { t ->
                        DebugLog.e("SystemUIPlugin", "failed to attach control-center layout hook", t)
                    }
            }
            if (cardResizeHooker != null) {
                runCatching { attach(cardResizeHooker, state.classLoader) }
                    .onFailure { t ->
                        DebugLog.e("SystemUIPlugin", "failed to attach card-resize plugin hook", t)
                    }
            }
            if (mediaDeviceIconHooker != null) {
                runCatching { attach(mediaDeviceIconHooker, state.classLoader) }
                    .onFailure { t ->
                        DebugLog.e("SystemUIPlugin", "failed to attach media-device-icon plugin hook", t)
                    }
            }
            if (deviceCenterSingleRowHooker != null) {
                runCatching { attach(deviceCenterSingleRowHooker, state.classLoader) }
                    .onFailure { t ->
                        DebugLog.e("SystemUIPlugin", "failed to attach device-center single-row hook", t)
                    }
            }
            if (appVolumeHooker != null) {
                runCatching { attach(appVolumeHooker, state.classLoader) }
                    .onFailure { t -> DebugLog.e("SystemUIPlugin", "failed to attach app volume hook", t) }
            }
            if (headsetAncHooker != null) {
                runCatching { attach(headsetAncHooker, state.classLoader) }
                    .onFailure { t -> DebugLog.e("SystemUIPlugin", "failed to attach headset ANC hook", t) }
            }
            if (extraDimIconHooker != null) {
                runCatching { attach(extraDimIconHooker, state.classLoader) }
                    .onFailure { t -> DebugLog.e("SystemUIPlugin", "failed to attach extra-dim icon hook", t) }
            }
            run {
                runCatching { attach(mediaSuperIslandWhitelistHooker, state.classLoader) }
                    .onFailure { t ->
                        DebugLog.e("SystemUIPlugin", "failed to attach media Super Island plugin hook", t)
                    }
            }
        } finally { sharedSession?.close() }
        DebugLog.i("SystemUIPlugin", "attached shared plugin hooks loader=${System.identityHashCode(state.classLoader)} component=${state.componentClass}")
    }

    private fun attachAodPluginHooker(state: HotReloadPluginState) {
        if (activeAodSessions.containsKey(state.pluginInstance)) return
        val hooker = AodStatusIconHooker()
        runCatching { attach(hooker, state.classLoader) }
            .onSuccess {
                activeAodSessions[state.pluginInstance] = AodPluginSession(state, hooker)
                DebugLog.i("SystemUIPlugin", "attached AOD plugin ${state.componentClass}")
            }
            .onFailure { error ->
                detach(hooker)
                DebugLog.e("SystemUIPlugin", "failed to attach AOD plugin ${state.componentClass}", error)
            }
    }

    private fun isControlCenterPlugin(componentName: ComponentName): Boolean {
        return componentName.packageName == "miui.systemui.plugin" ||
            componentName.className == "miui.systemui.controlcenter.MiuiControlCenter"
    }

    private fun isAodPlugin(componentName: ComponentName): Boolean =
        isAodPlugin(componentName.packageName, componentName.className)

    private fun isAodPlugin(packageName: String?, className: String?): Boolean =
        packageName == "com.miui.aod" && className == "com.miui.aod.doze.DozeServicePluginImpl"
}
