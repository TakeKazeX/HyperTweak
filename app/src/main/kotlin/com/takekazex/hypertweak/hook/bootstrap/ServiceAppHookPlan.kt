package com.takekazex.hypertweak.hook.bootstrap

import com.takekazex.hypertweak.hook.rules.aicr.AicrBrowserWhitelistHooker
import com.takekazex.hypertweak.hook.rules.aicr.AicrDefaultBrowserHooker
import com.takekazex.hypertweak.hook.rules.aicr.AicrCopyDirectFreeformHooker
import com.takekazex.hypertweak.hook.rules.googleapp.GoogleAppProcessPolicy
import com.takekazex.hypertweak.hook.rules.googleapp.GoogleAppRuntime
import com.takekazex.hypertweak.hook.rules.guardprovider.GuardProviderEnvironmentCheckHooker
import com.takekazex.hypertweak.hook.rules.guardprovider.GuardProviderUploadAppListHooker
import com.takekazex.hypertweak.hook.rules.lbe.LbeClipboardToastHooker
import com.takekazex.hypertweak.hook.rules.milink.MiLinkHpplayHooker
import com.takekazex.hypertweak.hook.rules.module.ModuleStatusHooker
import com.takekazex.hypertweak.hook.rules.module.RestartBroadcastHooker
import com.takekazex.hypertweak.hook.rules.powerkeeper.FcmLivePowerKeeperHooker
import com.takekazex.hypertweak.hook.rules.powerkeeper.PowerKeeperWhitelistRestoreHooker
import com.takekazex.hypertweak.hook.rules.screenshot.ScreenshotAutoFrameHooker
import com.takekazex.hypertweak.hook.rules.screenshot.ScreenshotClipboardHooker
import com.takekazex.hypertweak.hook.rules.screenshot.ScreenshotSaveDirectoryHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.SecurityCoreBubbleAppListHooker
import com.takekazex.hypertweak.hook.rules.settings.BluetoothPluginHooker
import com.takekazex.hypertweak.hook.rules.system.PasskeyHooker
import com.takekazex.hypertweak.hook.rules.system.SpatialAudioBlockerHooker
import com.takekazex.hypertweak.hook.rules.system.ThemeDrmRevalidationHooker
import com.takekazex.hypertweak.hook.rules.systemui.SystemUiScreenshotSoundHooker
import com.takekazex.hypertweak.hook.rules.thememanager.ThemeManagerRightsCheckHooker
import com.takekazex.hypertweak.hook.rules.trustservice.MiTrustRiskMonitoringHooker
import com.takekazex.hypertweak.hook.rules.xmsf.UnlockFocusAuthHooker

/** Host-owned installation order; factories run only when the caller installs the plan. */
internal object ServiceAppHookPlan {
    fun steps(packageName: String, processName: String): List<HookStep> = buildList {
        when (packageName) {
            com.takekazex.hypertweak.settings.contract.AnalyticsSettingsKeys.PACKAGE -> {
                hook { com.takekazex.hypertweak.hook.rules.analytics.AnalyticsTelemetryHooker }
            }
            com.takekazex.hypertweak.settings.contract.MiSettingsSettingsKeys.PACKAGE -> {
                if (processName == packageName) hook { com.takekazex.hypertweak.hook.rules.misettings.RefreshRateListHooker }
                if (processName == packageName) hook { com.takekazex.hypertweak.hook.rules.misettings.AppRefreshRateRowsHooker }
            }
            com.takekazex.hypertweak.settings.contract.PhraseSettingsKeys.PACKAGE -> {
                if (processName == packageName) hook { com.takekazex.hypertweak.hook.rules.phrase.PhraseLimitHooker }
            }
            com.takekazex.hypertweak.settings.contract.SmsSettingsKeys.PACKAGE -> {
                if (processName == packageName) hook { com.takekazex.hypertweak.hook.rules.sms.SmsCodeHooker }
            }
            com.takekazex.hypertweak.settings.contract.ScreenRecorderSettingsKeys.PACKAGE -> {
                if (processName == packageName) hook { com.takekazex.hypertweak.hook.rules.screenrecorder.ScreenRecorderHooker }
            }
            "com.miui.screenshot" -> {
                // HyperOS delegates normal screenshots to this process. Its provider hard-codes
                // screenshot.ogg, which is the short AOSP-style click on this CN build; redirect
                // that URI to the ROM's longer shutter sound when the lockscreen-bar tweak is on.
                hook { SystemUiScreenshotSoundHooker }
                // Frame preparation must start before the two full save-family walks, so a cold
                // first capture has the best chance of reaching a fully protected save contract.
                hook { ScreenshotAutoFrameHooker }
                hook { ScreenshotSaveDirectoryHooker }
                hook { ScreenshotClipboardHooker }
                hook { com.takekazex.hypertweak.hook.rules.screenshot.ScreenshotHideStatusBarHooker }
            }
            "com.lbe.security.miui" -> {
                hook { LbeClipboardToastHooker }
            }
            "com.miui.securitycore" -> {
                hook { RestartBroadcastHooker }
                hook { SecurityCoreBubbleAppListHooker }
            }
            "com.miui.powerkeeper" -> {
                hook { RestartBroadcastHooker }
                hook { FcmLivePowerKeeperHooker }
                hook { PowerKeeperWhitelistRestoreHooker }
                // Per-app refresh rates chosen on MiSettings' custom high refresh page.
                if (processName == packageName) hook { com.takekazex.hypertweak.hook.rules.powerkeeper.AppRefreshRateHooker }
            }
            com.takekazex.hypertweak.settings.contract.GameEnhanceKeys.PACKAGE -> {
                if (processName == packageName) hook { com.takekazex.hypertweak.hook.rules.joyose.GameEnhanceCutoffHooker }
            }
            "com.google.android.googlequicksearchbox" -> {
                // Keep the package scope for Lens/OMNI features, but dispatch only in their UI process.
                if (GoogleAppProcessPolicy.ownsUi(packageName, processName)) {
                    hook { GoogleAppRuntime }
                }
            }
            "com.android.thememanager" -> {
                // Local/third-party theme apply gate. The framework-side counterpart lives in
                // system_server (ThemeDrmRevalidationHooker).
                hook { ThemeManagerRightsCheckHooker }
            }
            "com.xiaomi.xmsf" -> {
                hook { RestartBroadcastHooker }
                hook { UnlockFocusAuthHooker }
            }
            "com.xiaomi.scanner" -> {
                hook { RestartBroadcastHooker }
                hook { PasskeyHooker }
            }
            "com.xiaomi.trustservice" -> {
                hook { RestartBroadcastHooker }
                hook { MiTrustRiskMonitoringHooker }
            }
            "com.miui.guardprovider" -> {
                hook { RestartBroadcastHooker }
                hook { GuardProviderEnvironmentCheckHooker }
                hook { GuardProviderUploadAppListHooker }
            }
            "com.milink.service" -> {
                hook { RestartBroadcastHooker }
                hook { MiLinkHpplayHooker }
                hook { com.takekazex.hypertweak.hook.rules.milink.MiLinkSubScreenAppsHooker }
                if (processName == packageName) hook { com.takekazex.hypertweak.hook.rules.milink.MiPlayCastFitHooker }
                if (processName == com.takekazex.hypertweak.hook.rules.milink.MiLinkClipboardRegionHooker.PROCESS) {
                    hook { com.takekazex.hypertweak.hook.rules.milink.MiLinkClipboardRegionHooker }
                }
                hook { SpatialAudioBlockerHooker }
            }
            com.takekazex.hypertweak.hook.rules.mirror.MirrorAllAppsHooker.PACKAGE -> {
                if (processName == packageName) hook { com.takekazex.hypertweak.hook.rules.mirror.MirrorAllAppsHooker }
            }
            "com.xiaomi.bluetooth" -> {
                hook { RestartBroadcastHooker }
                hook { BluetoothPluginHooker }
                hook { SpatialAudioBlockerHooker }
                hook { com.takekazex.hypertweak.hook.rules.system.HeadsetAncProviderAllowlistHooker }
            }
            com.takekazex.hypertweak.hook.rules.mishare.MiShareBrowserHooker.PACKAGE -> {
                hook { com.takekazex.hypertweak.hook.rules.mishare.MiShareBrowserHooker }
            }
            com.takekazex.hypertweak.hook.rules.contentextension.TaplusBrowserHooker.PACKAGE -> {
                hook { com.takekazex.hypertweak.hook.rules.contentextension.TaplusBrowserHooker }
            }
            com.takekazex.hypertweak.hook.rules.quicksearchbox.QsbBrowserHooker.PACKAGE -> {
                if (processName == packageName) {
                    hook { com.takekazex.hypertweak.hook.rules.quicksearchbox.QsbBrowserHooker }
                    hook { com.takekazex.hypertweak.hook.rules.quicksearchbox.QsbEngineHooker }
                    hook { com.takekazex.hypertweak.hook.rules.quicksearchbox.QsbEngineRefreshHooker }
                }
            }
            "com.xiaomi.aicr" -> {
                hook { AicrBrowserWhitelistHooker }
                hook { AicrDefaultBrowserHooker }
                if (processName == AicrCopyDirectFreeformHooker.COGNITION ||
                    processName == AicrCopyDirectFreeformHooker.ACTION_PROVIDER
                ) hook { AicrCopyDirectFreeformHooker }
            }
            "com.takekazex.hypertweak" -> {
                hook { ModuleStatusHooker }
            }
        }
    }
}
