package com.takekazex.hypertweak.hook.bootstrap

import com.takekazex.hypertweak.hook.rules.systemui.aod.AODHooker
import com.takekazex.hypertweak.hook.rules.aicr.AicrDefaultBrowserHooker
import com.takekazex.hypertweak.hook.rules.freeform.ForceSplitScreenHooker
import com.takekazex.hypertweak.settings.contract.FreeformSettingsKeys
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.HideFingerprintIcon
import com.takekazex.hypertweak.hook.rules.systemui.gesturebar.HideBottomBarHooker
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.HideLockscreenStatusBarHooker
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.KeyguardFingerprintAvoidHooker
import com.takekazex.hypertweak.hook.rules.systemui.media.MediaCardAodHooker
import com.takekazex.hypertweak.hook.rules.systemui.media.MediaCardHideAppIconHooker
import com.takekazex.hypertweak.hook.rules.systemui.media.MediaCardHideDeviceSwitchHooker
import com.takekazex.hypertweak.hook.rules.systemui.media.MultiSessionMediaIslandHooker
import com.takekazex.hypertweak.hook.rules.systemui.media.MediaCardSwipeHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationExpandHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationGroupHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationMiniWindowHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationOrderHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationWhitelistBypassHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationIconLevelHooker
import com.takekazex.hypertweak.hook.rules.systemui.freeform.FreeformBlurTransitionHooker
import com.takekazex.hypertweak.hook.rules.systemui.freeform.MotionCuesFreeformHooker
import com.takekazex.hypertweak.hook.rules.systemui.RecentsStatusBarHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.AppDetailsIconLaunchHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.AppDetailsActionsHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.AppLinkManagementHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.MoreAppInfoHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterSidebarHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterGameBoosterHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterPopupHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterDockHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterDockShortcutsHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterDockHost
import com.takekazex.hypertweak.hook.rules.system.NativePhotoPickerHooker
import com.takekazex.hypertweak.hook.rules.system.NativeFilePickerHooker
import com.takekazex.hypertweak.hook.rules.system.VolumeKeyStepsHooker
import com.takekazex.hypertweak.hook.rules.system.BatteryAutoPowerSaveHooker
import com.takekazex.hypertweak.hook.rules.settings.HyperOsAiEntriesHooker
import com.takekazex.hypertweak.hook.rules.systemui.SystemUIPluginHooker
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenChargingDetailHooker
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenBottomTextHooker
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenDateHooker
import com.takekazex.hypertweak.hook.rules.systemui.glass.GlassMaterialHooker
import com.takekazex.hypertweak.hook.rules.intentresolver.SharePanelHooker
import com.takekazex.hypertweak.hook.rules.system.GestureBarTransitionHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.hook.rules.backgesture.AospBackSystemUiHooker
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.preferences.RuntimeSettingsPreferences
import com.takekazex.hypertweak.hook.base.BaseHooker
import com.takekazex.hypertweak.hook.runtime.settings.SettingsReloadDispatcher
import com.takekazex.hypertweak.hook.runtime.settings.SettingsParticipantRegistry

/** Process-side effects. The app-side schema never constructs or initializes these hookers. */
internal object RuntimeSettingsParticipants {
    class Actions(
        val icons: (Set<String>) -> Boolean,
        val publishNative: () -> Unit,
        val aod: () -> Boolean,
        val header: (Set<String>) -> Unit,
        val notificationText: (Set<String>) -> Unit,
        val hookers: () -> List<BaseHooker>,
        val retired: () -> Boolean,
        val ime: () -> Boolean = { com.takekazex.hypertweak.hook.rules.ime.AospImeHooker.refreshSettings() }
    )

    fun install(dispatcher: SettingsReloadDispatcher, processName: String, isSystemServer: Boolean, actions: Actions) {
        val registry = SettingsParticipantRegistry(RuntimeSettingsGroups.forProcess(processName, isSystemServer))
        fun registerForProcess(id: String, apply: (Set<String>) -> Boolean) = registry.register(id, apply)
        // SettingsAppHookPlan installs page-only hookers in Settings' main process; its side
        // processes have no such pages, so those participants have nothing to apply there.
        val settingsSideProcess = processName.startsWith("com.android.settings:")
        registerForProcess(RuntimeSettingsGroups.POWER_BUTTON) { _ ->
            if (isSystemServer) com.takekazex.hypertweak.hook.rules.system.DefaultAssistantHooker.applyAlignment()
            true
        }
        registerForProcess(RuntimeSettingsGroups.EXPERIMENTAL_CAPABILITIES) { keys ->
            val platform = com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
            fun changed(key: String) = keys.isEmpty() || key in keys
            if (isSystemServer) {
                val visual = !changed(platform.KEY_UNLOCK_MORE_VISUAL_PERCEPTION) ||
                    com.takekazex.hypertweak.hook.rules.system.AonRuntimeGateHooker.refreshSettings()
                val gestures = !changed(platform.KEY_UNLOCK_MORE_AON_GESTURES) ||
                    com.takekazex.hypertweak.hook.rules.system.AonGestureFeatureHooker.refreshSettings()
                val display = !changed(platform.KEY_UNLOCK_ADAPTIVE_REFRESH_PRO) ||
                    com.takekazex.hypertweak.hook.rules.system.AdaptiveRefreshRuntimeHooker.refreshSettings()
                visual && gestures && display
            } else {
                val display = !changed(platform.KEY_UNLOCK_ADAPTIVE_REFRESH_PRO) ||
                    com.takekazex.hypertweak.hook.rules.settings.AdaptiveRefreshSettingsHooker.refreshSettings()
                val pages = settingsSideProcess ||
                    com.takekazex.hypertweak.hook.rules.settings.ExperimentalSettingsRefreshHooker.refreshSettings()
                display && pages
            }
        }
        registerForProcess(RuntimeSettingsGroups.CAMERA) { _ ->
            com.takekazex.hypertweak.hook.rules.camera.CameraRuntimeSettingsHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.PHONE_NETWORK_TYPE) { _ ->
            com.takekazex.hypertweak.hook.rules.phone.NetworkTypeMenuHooker.refreshSettings()
        }
        // These pages re-read their switches on the next open; the hookSetting slots are the
        // whole live state.
        registerForProcess(RuntimeSettingsGroups.SETTINGS_DISPLAY_NETWORK) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.MISETTINGS_REFRESH_RATE) { _ -> true }
        // Rows re-render on their next bind; PowerKeeper reads the slot on each foreground change.
        registerForProcess(RuntimeSettingsGroups.APP_REFRESH_RATES) { _ -> true }
        // Both hookers gate per call; FlipHome rebuilds its list on the next allow-list load.
        registerForProcess(RuntimeSettingsGroups.FLIP_OUTER_SCREEN) { _ -> true }
        // BottomCornerActionHooker reads its refreshed hookSetting slots on every corner gesture.
        registerForProcess(RuntimeSettingsGroups.BOTTOM_CORNERS) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.MIRROR_SEND_APP) { _ ->
            com.takekazex.hypertweak.hook.rules.mirror.MirrorAllAppsHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.MONET) { _ ->
            com.takekazex.hypertweak.hook.rules.systemui.ImmediateMonetRefreshHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.MODULE_ENTRY) { _ ->
            settingsSideProcess || com.takekazex.hypertweak.hook.rules.module.SettingsHooker.refreshSettings()
        }
        // Presence of switch-gated hookers is refreshed around every delivery by the dispatcher.
        registerForProcess(RuntimeSettingsGroups.POLICY_FEATURES) { _ ->
            if (processName == "com.android.settings") {
                com.takekazex.hypertweak.hook.rules.settings.GlobalSettingsInterfaceHooker.refreshSettings()
            } else true
        }
        // Callback policies read refreshed slots. Already-created Settings/download/Bluetooth
        // screens must be reopened; snapshot delivery does not recreate user-owned screens.
        registerForProcess(RuntimeSettingsGroups.IME) { _ ->
            if (isSystemServer) com.takekazex.hypertweak.hook.rules.ime.AospImeSystemHooker.refreshSettings()
            else actions.ime()
        }
        registerForProcess(RuntimeSettingsGroups.PASSIVE_POLICIES) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.DOWNLOAD_FOCUS) { _ ->
            // SystemUI only reads the auth gate's hookSetting slot; the provider republishes.
            if (processName != "com.android.systemui") {
                com.takekazex.hypertweak.hook.rules.downloads.DownloadFocusNotificationHooker.refreshSettings()
            }
            true
        }
        // The page exit reads only its hookSetting slot, refreshed with every accepted snapshot.
        registerForProcess(RuntimeSettingsGroups.FLASHLIGHT_PAGE) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.GOOGLE_APP) { _ ->
            com.takekazex.hypertweak.hook.rules.googleapp.GoogleAppRuntime.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.GOOGLE_SETTINGS) { _ ->
            settingsSideProcess || com.takekazex.hypertweak.hook.rules.settings.GoogleServicesSettingsHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.GMS_RESTRICTIONS) { _ ->
            com.takekazex.hypertweak.hook.rules.system.SystemConfigHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.PASSKEY) { _ ->
            com.takekazex.hypertweak.hook.rules.system.PasskeyHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.FCM) { _ ->
            if (isSystemServer) com.takekazex.hypertweak.hook.rules.system.FcmLiveSystemHooker.refreshSettings()
            else com.takekazex.hypertweak.hook.rules.powerkeeper.FcmLivePowerKeeperHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.ICONS) { keys ->
            actions.icons(keys)
        }
        registerForProcess(RuntimeSettingsGroups.NATIVE_PHOTO_PICKER) { _ ->
            NativePhotoPickerHooker.refreshSettings(); true
        }
        registerForProcess(RuntimeSettingsGroups.NATIVE_FILE_PICKER) { _ ->
            NativeFilePickerHooker.refreshSettings(); true
        }
        registerForProcess(RuntimeSettingsGroups.FORCE_SCREENSHOT) { _ ->
            com.takekazex.hypertweak.hook.rules.system.ForceScreenshotHooker.refreshSettings()
            com.takekazex.hypertweak.hook.rules.system.ForceScreenshotExtrasHooker.refreshSettings()
            true
        }
        // PackageManagerHooker reads slots refreshed before group dispatch.
        registerForProcess(RuntimeSettingsGroups.PACKAGE_MANAGER) { _ -> true }
        // LauncherApkShareRouteHooker reads its slot, refreshed before group dispatch.
        registerForProcess(RuntimeSettingsGroups.LAUNCHER_SHARE_ROUTE) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.AOSP_INSTALLER) { _ ->
            com.takekazex.hypertweak.hook.rules.system.AospPackageInstallerHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.AOSP_SYSTEM_UI) { _ ->
            com.takekazex.hypertweak.hook.rules.systemui.UnlockClipboardHooker.refreshSettings()
            com.takekazex.hypertweak.hook.rules.systemui.ExtendUnlockHooker.refreshSettings()
            com.takekazex.hypertweak.hook.rules.systemui.AospSystemUiPluginBlockHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.AOSP_SECURITY) { _ ->
            // Both hookers are installed only in the main process; side processes have no page.
            if (processName == "com.miui.securitycenter") {
                com.takekazex.hypertweak.hook.rules.securitycenter.AospAppInfoEntryHooker.refreshSettings()
                com.takekazex.hypertweak.hook.rules.securitycenter.AospAppManagerEntryHooker.refreshSettings()
            }
            true
        }
        registerForProcess(RuntimeSettingsGroups.DARK_MODE) { _ ->
            com.takekazex.hypertweak.hook.rules.system.DarkModeScheduleHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.SCREEN_RECORDER) { _ ->
            com.takekazex.hypertweak.hook.rules.screenrecorder.ScreenRecorderHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.SCREENSHOT) { _ -> Preferences.invalidateRuntimeReadCache(); true }
        registerForProcess(RuntimeSettingsGroups.BACK) { _ ->
            RuntimeSettingsPreferences.dispatch(setOf(RuntimeSettingsGroups.BACK))
            if (processName == "com.android.systemui") AospBackSystemUiHooker.refreshPreferences()
            true
        }
        registerForProcess(RuntimeSettingsGroups.NATIVE) { _ -> actions.publishNative(); true }
        registerForProcess(RuntimeSettingsGroups.VOLUME) { keys ->
            if (isSystemServer) {
                VolumeKeyStepsHooker.refreshConfiguration()
                com.takekazex.hypertweak.hook.rules.system.VolumeFirstPressHooker.refreshSettings()
                com.takekazex.hypertweak.hook.rules.system.MiSoundVolumeEntryHooker.refreshSettings()
            } else if (processName == "com.android.systemui" &&
                (keys.isEmpty() || SystemUiSettingsKeys.KEY_VOLUME_APP_VOLUME in keys ||
                    SystemUiSettingsKeys.KEY_VOLUME_HEADSET_ANC in keys)) {
                SystemUIPluginHooker.reloadControlCenterSettings()
            }
            true
        }
        // The settings store publishes the hook snapshots before dispatch.
        registerForProcess(RuntimeSettingsGroups.FREEFORM) { keys ->
            if (isSystemServer && (keys.isEmpty() || FreeformSettingsKeys.KEY_FORCE_SPLIT in keys)) {
                ForceSplitScreenHooker.refreshSettings()
            }
            true
        }
        registerForProcess(RuntimeSettingsGroups.AICR_FREEFORM) { _ -> true }
        // system_server: the hooker re-reads the attach switch per transition.
        registerForProcess(RuntimeSettingsGroups.GESTURE_BAR) { _ ->
            Preferences.invalidateRuntimeReadCache()
            GestureBarTransitionHooker.refreshSettings()
            true
        }
        // SystemUI: the draw hooks cache the switches, so refresh those copies. Disabling also
        // repaints the handle views, because suppressing onDraw leaves the last frame on screen.
        registerForProcess(RuntimeSettingsGroups.GESTURE_BAR_UI) { _ ->
            Preferences.invalidateRuntimeReadCache()
            HideBottomBarHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.XMSF) { _ -> Preferences.invalidateRuntimeReadCache(); true }
        // Re-evaluate presence only; cold targets use each feature's managed preparation.
        registerForProcess(RuntimeSettingsGroups.GATED_FEATURES) { keys ->
            Preferences.invalidateRuntimeReadCache()
            var applied = true
            actions.hookers().filterIsInstance<com.takekazex.hypertweak.hook.rules.mediaeditor.MediaEditorFeatureHooker>()
                .forEach { if (!it.refreshModules()) applied = false }
            actions.hookers().filterIsInstance<AicrDefaultBrowserHooker>().forEach { hooker ->
                runCatching { hooker.refreshPresentation() }.onFailure {
                    applied = false
                    DebugLog.w("HookEntry", "gated refresh failed hooker=${hooker.hookerName}", it)
                }
            }
            if (processName == "com.miui.securitycenter" &&
                (com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys.KEY_SECURITY_CENTER_MORE_BATTERY_INFO in keys ||
                    com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys.KEY_SECURITY_CENTER_BATTERY_HEALTH_ALGORITHM in keys)) {
                actions.hookers().filterIsInstance<com.takekazex.hypertweak.hook.rules.securitycenter.battery.MoreBatteryInfoHooker>()
                    .forEach { it.refreshExistingPage() }
            }
            applied
        }
        registerForProcess(RuntimeSettingsGroups.APP_DETAILS) { _ ->
            if (processName == "com.miui.securitycenter") {
                AppDetailsIconLaunchHooker.refreshSettings()
                AppDetailsActionsHooker.refreshSettings()
                AppLinkManagementHooker.refreshSettings()
                MoreAppInfoHooker.refreshSettings()
            }
            true
        }
        registerForProcess(RuntimeSettingsGroups.SECURITY_GAMEBOOSTER) { _ ->
            if (SecurityCenterGameBoosterHooker.ownsProcess(processName)) SecurityCenterGameBoosterHooker.refreshSettings() else true
        }
        registerForProcess(RuntimeSettingsGroups.SECURITY_POPUPS) { _ ->
            if (processName == SecurityCenterDockHost.PROCESS) SecurityCenterPopupHooker.refreshSettings() else true
        }
        registerForProcess(RuntimeSettingsGroups.SECURITY_SIDEBAR) { _ ->
            if (processName == SecurityCenterDockHost.PROCESS) SecurityCenterSidebarHooker.refreshSettings() else true
        }
        registerForProcess(RuntimeSettingsGroups.SECURITY_DOCK) { _ ->
            if (processName == SecurityCenterDockHost.PROCESS) SecurityCenterDockHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.SECURITY_DOCK_SHORTCUTS) { _ ->
            if (processName == SecurityCenterDockHost.PROCESS) SecurityCenterDockShortcutsHooker.refreshSettings() else true
        }
        registerForProcess(RuntimeSettingsGroups.SECURITY_CHECKS) { _ -> Preferences.invalidateRuntimeReadCache(); true }
        registerForProcess(RuntimeSettingsGroups.SECURITY_PRIVACY) { _ ->
            com.takekazex.hypertweak.hook.rules.securitycenter.privacy.SecurityCenterPrivacyEntriesHooker.refreshSettings()
            true
        }
        // Presence-only groups: the dispatcher refreshes switch-gated hookers around delivery.
        registerForProcess(RuntimeSettingsGroups.SECURITY_WARNINGS) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.SECURITY_BUBBLES) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.SECURITY_CLIPBOARD) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.SECURITY_APP_LOCK) { _ ->
            if (processName == "com.miui.securitycenter") {
                com.takekazex.hypertweak.hook.rules.securitycenter.AppLockPinScrambleHooker.refreshSettings()
            }
            true
        }
        registerForProcess(RuntimeSettingsGroups.BARRAGE) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.GAME_ENHANCE) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.BUSINESS_HALL_ADS) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.OFFLINE_CONFIG) { _ -> Preferences.invalidateRuntimeReadCache(); true }
        registerForProcess(RuntimeSettingsGroups.XIAOAI_GESTURES) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.SETTINGS_AI) { _ ->
            HyperOsAiEntriesHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.WIFI_DETAILS) { keys ->
            if (processName == "com.android.settings") {
                com.takekazex.hypertweak.hook.rules.settings.WifiDetailsHooker.refreshSettings(keys)
            }
            true
        }
        registerForProcess(RuntimeSettingsGroups.ANALYTICS) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.PHRASE) { _ ->
            processName != com.takekazex.hypertweak.settings.contract.PhraseSettingsKeys.PACKAGE ||
                com.takekazex.hypertweak.hook.rules.phrase.PhraseLimitHooker.refreshEditors()
        }
        registerForProcess(RuntimeSettingsGroups.SMS) { _ ->
            com.takekazex.hypertweak.hook.rules.sms.SmsCodeHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.FORCE_GROUP_EXEMPTIONS) { _ ->
            com.takekazex.hypertweak.hook.rules.system.ForceGroupExemptionHooker.recoverHotReloadHosts()
            true
        }
        registerForProcess(RuntimeSettingsGroups.HTML_VIEWER_MILLET) { _ ->
            com.takekazex.hypertweak.hook.rules.system.HtmlViewerMilletHooker.refreshFeatureState()
            true
        }
        registerForProcess(RuntimeSettingsGroups.MARKET) { _ ->
            com.takekazex.hypertweak.hook.rules.market.MarketHooker.refreshViews()
            true
        }
        registerForProcess(RuntimeSettingsGroups.COMMUNITY) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.SHARE_PANEL) { _ ->
            SharePanelHooker.refreshSettings()
            true
        }
        // Keyguard battery row: SystemUI's keyguard status bar (Duo) and the AOD plugin rows
        // (SystemUI-hosted plugin or the standalone AOD process).
        registerForProcess(RuntimeSettingsGroups.AOD) { _ -> actions.aod() }
        registerForProcess(RuntimeSettingsGroups.AOD_CAPABILITY) { _ ->
            AODHooker.refreshSettings()
            // Report the AOD refresh like the AOD group does, so a failed one is retried.
            if (processName == "com.android.systemui") actions.aod() else true
        }
        registerForProcess(RuntimeSettingsGroups.NOTIFICATION_ICONS) { _ ->
            NotificationIconLevelHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.NOTIFICATION_GROUPS) { _ ->
            NotificationGroupHooker.refreshSettings()
        }
        // Switch-gated: installing and retiring the hook already refreshes the shown groups.
        registerForProcess(RuntimeSettingsGroups.NOTIFICATION_GROUP_IDENTITY) { _ -> true }
        registerForProcess(RuntimeSettingsGroups.NOTIFICATION_ORDER) { _ ->
            NotificationOrderHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.NOTIFICATION_EXPAND) { _ ->
            NotificationExpandHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.NOTIFICATION_MINI_WINDOW) { _ ->
            NotificationMiniWindowHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.NOTIFICATION_WHITELIST) { _ ->
            NotificationWhitelistBypassHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.FREEFORM_BLUR) { _ ->
            FreeformBlurTransitionHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.MOTION_CUES_FREEFORM) { _ ->
            MotionCuesFreeformHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.RECENTS_STATUS_BAR) { _ ->
            RecentsStatusBarHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.KEYGUARD) { _ ->
            Preferences.invalidateRuntimeReadCache()
            HideLockscreenStatusBarHooker.refreshSettings()
            LockscreenDateHooker.refreshSettings()
            HideFingerprintIcon.refreshSettings()
            com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenPinScrambleHooker.refreshSettings()
            com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenPinGlassKeysHooker.refreshSettings()
            com.takekazex.hypertweak.hook.rules.systemui.lockscreen.BouncerFingerprintHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.HEADER) { keys ->
            actions.header(keys)
            true
        }
        registerForProcess(RuntimeSettingsGroups.NOTIFICATION_TEXT) { keys ->
            actions.notificationText(keys)
            true
        }
        registerForProcess(RuntimeSettingsGroups.MEDIA_CARD) { _ ->
            MediaCardAodHooker.refreshSettings()
            MediaCardHideAppIconHooker.refreshSettings()
            MediaCardHideDeviceSwitchHooker.refreshSettings()
            MediaCardSwipeHooker.refreshSettings()
            SystemUIPluginHooker.reloadControlCenterSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.CONTROL_CENTER_PLUGIN) { _ ->
            SystemUIPluginHooker.reloadControlCenterSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.GLASS) { _ ->
            GlassMaterialHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.CONTROL_CENTER_CELLULAR) { _ ->
            com.takekazex.hypertweak.hook.rules.systemui.controlcenter.CellularDetailFiveGHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.CONTROL_CENTER_FIVEG_TILE) { _ ->
            com.takekazex.hypertweak.hook.rules.systemui.controlcenter.ControlCenterFiveGTileHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.CONTROL_CENTER_STYLE) { _ ->
            if (processName == "com.android.systemui") {
                com.takekazex.hypertweak.hook.rules.systemui.controlcenter.ControlCenterStyleHooker.refreshSettings()
            }
            true
        }
        registerForProcess(RuntimeSettingsGroups.CONTROL_CENTER_PRIVACY) { _ ->
            com.takekazex.hypertweak.hook.rules.systemui.icon.PrivacyIndicatorHooker.refreshSettings()
            com.takekazex.hypertweak.hook.rules.systemui.icon.ControlCenterPrivacyHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.LOCKSCREEN) { _ ->
            Preferences.invalidateRuntimeReadCache()
            LockscreenBottomTextHooker.refreshSettings()
            LockscreenChargingDetailHooker.refreshSettings()
            KeyguardFingerprintAvoidHooker.refreshSettings()
        }
        registerForProcess(RuntimeSettingsGroups.POWER_SAVE) { _ ->
            BatteryAutoPowerSaveHooker.refreshSettings()
            true
        }
        registerForProcess(RuntimeSettingsGroups.ISLANDS) { _ ->
            if (actions.retired()) true else {
                Preferences.invalidateRuntimeReadCache()
                MultiSessionMediaIslandHooker.refreshSettings()
                SystemUIPluginHooker.reloadIslandSettings()
            }
        }
        // The selected-keyboard set can change after a keyboard process starts; the IME
        // participant must already be present for the dynamic target to receive its snapshot.
        registry.install(always = setOf(RuntimeSettingsGroups.IME)) { id, apply ->
            dispatcher.register(id, apply)
        }
    }
}
