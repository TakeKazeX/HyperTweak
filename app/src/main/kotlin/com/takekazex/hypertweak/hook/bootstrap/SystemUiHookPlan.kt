package com.takekazex.hypertweak.hook.bootstrap

import com.takekazex.hypertweak.hook.rules.freeform.SystemUiFreeformHooker
import com.takekazex.hypertweak.hook.rules.backgesture.AospBackSystemUiHooker
import com.takekazex.hypertweak.hook.rules.module.RestartBroadcastHooker
import com.takekazex.hypertweak.hook.rules.system.BatteryAutoPowerSaveHooker
import com.takekazex.hypertweak.hook.rules.systemui.aod.AODHooker
import com.takekazex.hypertweak.hook.rules.systemui.aod.AodWallpaperHandoffHooker
import com.takekazex.hypertweak.hook.rules.systemui.AospSystemUiPluginBlockHooker
import com.takekazex.hypertweak.hook.rules.systemui.volume.AospVolumeExtrasHooker
import com.takekazex.hypertweak.hook.rules.systemui.volume.AospVolumeHapticHooker
import com.takekazex.hypertweak.hook.rules.systemui.ExtendUnlockHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.DownloadFocusAuthPluginHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.FocusNotificationWhitelistHooker
import com.takekazex.hypertweak.hook.rules.systemui.freeform.FreeformBlurTransitionHooker
import com.takekazex.hypertweak.hook.rules.systemui.freeform.MotionCuesFreeformHooker
import com.takekazex.hypertweak.hook.rules.systemui.RecentsStatusBarHooker
import com.takekazex.hypertweak.hook.rules.systemui.gesturebar.HideBottomBarHooker
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.HideFingerprintIcon
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.HideLockscreenStatusBarHooker
import com.takekazex.hypertweak.hook.rules.systemui.ImmediateMonetRefreshHooker
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.KeyguardFingerprintAvoidHooker
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenAllNotificationsHooker
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenBottomTextHooker
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenChargingDetailHooker
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenDateHooker
import com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenKeepNotificationsHooker
import com.takekazex.hypertweak.hook.rules.systemui.media.MediaCardAodHooker
import com.takekazex.hypertweak.hook.rules.systemui.media.MediaCardHideAppIconHooker
import com.takekazex.hypertweak.hook.rules.systemui.media.MediaCardHideDeviceSwitchHooker
import com.takekazex.hypertweak.hook.rules.systemui.media.MultiSessionMediaIslandHooker
import com.takekazex.hypertweak.hook.rules.systemui.media.MediaCardSwipeHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationAbsoluteTimeHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationBlockFoldHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationFontWeightHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationHeaderClockSecondsHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationHeaderHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationHeaderWeatherHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationExpandHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationGroupHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationGroupIdentityHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationMiniWindowHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationOrderHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationMonetTextColorHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationWhitelistBypassHooker
import com.takekazex.hypertweak.hook.rules.systemui.ProxyLaunchHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationIconLevelHooker
import com.takekazex.hypertweak.hook.rules.googleapp.GoogleLensLauncher
import com.takekazex.hypertweak.hook.rules.system.ContextualSearchSystemHooker
import com.takekazex.hypertweak.hook.rules.systemui.BottomCornerActionHooker
import com.takekazex.hypertweak.hook.rules.systemui.SystemUIPluginHooker
import com.takekazex.hypertweak.hook.rules.systemui.notification.SystemUiBubbleNotificationWhitelistHooker
import com.takekazex.hypertweak.hook.rules.systemui.SystemUiScreenshotSoundHooker
import com.takekazex.hypertweak.hook.rules.systemui.UnlockClipboardHooker
import com.takekazex.hypertweak.hook.rules.systemui.glass.GlassMaterialHooker
import com.takekazex.hypertweak.hook.rules.systemui.island.flashlight.FlashlightIslandRetentionHooker

/** Host-owned installation order; factories run only when the caller installs the plan. */
internal object SystemUiHookPlan {
    /**
     * Ultra-early hooks that must attach synchronously during `onPackageLoaded` before
     * `Application.onCreate()` and Dagger start constructing SystemUI services or loading plugins.
     */
    private val EARLY_TARGETS = setOf(
        RestartBroadcastHooker::class.java,
        com.takekazex.hypertweak.hook.base.ViewVisibilityRouter::class.java,
        com.takekazex.hypertweak.hook.base.ResourceValueRouter::class.java,
        AODHooker::class.java,
        SystemUIPluginHooker::class.java,
        AospSystemUiPluginBlockHooker::class.java,
    )

    fun earlySteps(packageName: String): List<HookStep> =
        steps(packageName, packageName).filter { it is HookStep.Install<*> && it.target in EARLY_TARGETS }

    fun deferredSteps(packageName: String, processName: String): List<HookStep> =
        steps(packageName, processName).filterNot { it is HookStep.Install<*> && it.target in EARLY_TARGETS }

    fun steps(packageName: String, processName: String): List<HookStep> = buildList {
        when (packageName) {
            "com.android.systemui" -> {
                hook { RestartBroadcastHooker }
                hook { com.takekazex.hypertweak.hook.base.ViewVisibilityRouter }
                hook { com.takekazex.hypertweak.hook.base.ResourceValueRouter }
                hook { AODHooker }
                hook { AodWallpaperHandoffHooker }
                hook { HideFingerprintIcon }
                hook { HideLockscreenStatusBarHooker }
                hook { com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenPinScrambleHooker }
                hook { com.takekazex.hypertweak.hook.rules.systemui.lockscreen.LockscreenPinGlassKeysHooker }
                hook { com.takekazex.hypertweak.hook.rules.systemui.lockscreen.BouncerFingerprintHooker }
                hook { NotificationHeaderClockSecondsHooker }
                hook { NotificationHeaderHooker }
                hook { NotificationHeaderWeatherHooker }
                hook { NotificationMonetTextColorHooker }
                hook { NotificationFontWeightHooker }
                hook { NotificationAbsoluteTimeHooker }
                hook { SystemUiScreenshotSoundHooker }
                hook { KeyguardFingerprintAvoidHooker }
                hook { LockscreenChargingDetailHooker }
                hook { LockscreenBottomTextHooker }
                hook { LockscreenDateHooker }
                hook { ImmediateMonetRefreshHooker }
                // Auto power save needs a persistent process: SystemUI holds DEVICE_POWER and is
                // always scoped, so the battery receiver lives here rather than in the app.
                hook { BatteryAutoPowerSaveHooker }
                hook { SystemUIPluginHooker }
                hook {
                    BottomCornerActionHooker(
                        launchLens = { GoogleLensLauncher.launch(it, fromBottomCorner = true) },
                        requestContextualSearch = ContextualSearchSystemHooker::requestFromSystemUi,
                    )
                }
                hook { AospSystemUiPluginBlockHooker }
                hook { AospVolumeHapticHooker }
                hook { AospBackSystemUiHooker }
                hook { AospVolumeExtrasHooker }
                hook { ExtendUnlockHooker }
                hook { ProxyLaunchHooker }
                hook { com.takekazex.hypertweak.hook.rules.systemui.controlcenter.CellularDetailFiveGHooker }
                hook { com.takekazex.hypertweak.hook.rules.systemui.controlcenter.ControlCenterFiveGTileHooker }
                hook { com.takekazex.hypertweak.hook.rules.systemui.controlcenter.ControlCenterStyleHooker }
                hook { UnlockClipboardHooker }
                hook { HideBottomBarHooker }
                add(HookStep.Icons)
                hook { GlassMaterialHooker }
                hook { MediaCardAodHooker }
                hook { MediaCardHideAppIconHooker }
                hook { MediaCardHideDeviceSwitchHooker }
                hook { MultiSessionMediaIslandHooker }
                hook { MediaCardSwipeHooker }
                hook { LockscreenAllNotificationsHooker }
                hook { LockscreenKeepNotificationsHooker }
                hook { FocusNotificationWhitelistHooker }
                // Keeps the flashlight island open in its off state; the panel itself attaches
                // with the plugin session (IslandFlashlightHooker).
                hook { FlashlightIslandRetentionHooker }
                hook { DownloadFocusAuthPluginHooker }
                hook { NotificationGroupHooker }
                hook { NotificationGroupIdentityHooker }
                hook { NotificationOrderHooker }
                hook { NotificationExpandHooker }
                hook { NotificationMiniWindowHooker }
                hook { SystemUiFreeformHooker }
                hook { NotificationWhitelistBypassHooker }
                hook { SystemUiBubbleNotificationWhitelistHooker }
                // Notification fold suppression (its own switch) and the status-bar notification
                // icon level (native by default, delivered live).
                hook { NotificationBlockFoldHooker }
                hook { NotificationIconLevelHooker }
                // 多任务过渡模糊: the WM Shell multitasking classes reach this process through the
                // `com.miui.wm.shell` shared library declared in SystemUI's manifest, so the plain
                // SystemUI class loader resolves them (same channel as HideBottomBarHooker's
                // MiuiDecorationBottomView).
                hook { FreeformBlurTransitionHooker }
                if (processName == "com.android.systemui") hook { MotionCuesFreeformHooker }
                if (processName == "com.android.systemui") hook { RecentsStatusBarHooker }
                // ControlCenterLayoutHooker and ControlCenterCardResizeHooker attach only
                // through SystemUIPluginHooker: their target classes live in
                // the miui.systemui.plugin APK, whose PathClassLoader only exists after
                // PluginInstance.loadPlugin() runs — SystemUIPluginHooker attaches it with that
                // loader (see attachPluginHooker).
            }
        }
    }
}
