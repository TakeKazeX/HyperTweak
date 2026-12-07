package com.takekazex.hypertweak.hook.bootstrap

import com.takekazex.hypertweak.hook.rules.lbe.LbeClipboardToastHooker
import com.takekazex.hypertweak.hook.rules.module.RestartBroadcastHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.AospAppInfoEntryHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.AospAppManagerEntryHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.AppDetailsIconLaunchHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.AppDetailsActionsHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.AppLinkManagementHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.MoreAppInfoHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.NamedApkShareHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.battery.BatteryInfoHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.BerserkModeHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.BubbleNotificationWhitelistHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.CarrierOfflineConfigHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.battery.DetailedPowerDataHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.battery.LowBatteryWarningHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.battery.MoreBatteryInfoHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.battery.PowerRankingHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.battery.PowerSaveOverrideHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterDockHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterDockShortcutsHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterDockHost
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterSidebarHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterGameBoosterHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterPopupHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.privacy.SecurityCenterPrivacyEntriesHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.SecurityCenterSafetyChecksHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.SecurityCenterUsbInstallNetworkVerifyHooker
import com.takekazex.hypertweak.hook.rules.securitycenter.WarningCountdownHooker
import com.takekazex.hypertweak.hook.rules.system.PasskeyHooker

/** Host-owned installation order; factories run only when the caller installs the plan. */
internal object SecurityCenterHookPlan {
    /**
     * Early hooks that must attach synchronously before SecurityCenter's Application, services,
     * and static capability gates run. Page-only and DEX-deferred hooks run in parallel on
     * `HT-ColdAttach`.
     */
    private val EARLY_TARGETS = setOf(
        RestartBroadcastHooker::class.java,
        PasskeyHooker::class.java,
        BerserkModeHooker::class.java,
        PowerSaveOverrideHooker::class.java,
    )

    fun earlySteps(packageName: String, processName: String): List<HookStep> =
        steps(packageName, processName).filter { it is HookStep.Install<*> && it.target in EARLY_TARGETS }

    fun deferredSteps(packageName: String, processName: String): List<HookStep> =
        steps(packageName, processName).filterNot { it is HookStep.Install<*> && it.target in EARLY_TARGETS }

    fun steps(packageName: String, processName: String): List<HookStep> = buildList {
        when (packageName) {
            "com.miui.securitycenter" -> {
                // One DexKit bridge for the whole package dispatch: every consumer below reuses
                // the session opened here. Opening one per hooker cost seconds on the 81 MB APK
                // and pushed the auxiliary processes past ActivityManager's provider deadline.
                fun attachSecurityCenterHookers() {
                    hook { RestartBroadcastHooker }
                    // Default-credential writers live in the main Application on older builds and
                    // in CacheService (`.cache`) on OS4. Other Security Center processes have no
                    // target for this hook, so they must not pay its DEX resolution.
                    if (processName == packageName || processName == "$packageName.cache") {
                        hook { PasskeyHooker }
                    }
                    // Only the main application process owns the on-demand battery request receiver.
                    // Auxiliary Security Center processes must not start another sampling worker.
                    if (processName == packageName) {
                        hook { BatteryInfoHooker }
                    }
                    hook { BerserkModeHooker }
                    hook { BubbleNotificationWhitelistHooker }
                    hook { LowBatteryWarningHooker }
                    hook { DetailedPowerDataHooker }
                    hook { PowerRankingHooker }
                    // The 省电模式 pins come from Security Center's remote process (PowerSaveService),
                    // so this cannot be limited to the main application process.
                    hook { PowerSaveOverrideHooker }
                    // Anti-peeping capability checks also run in Security Center's remote process;
                    // the hooker limits preference and function-card changes to the main process.
                    hook { SecurityCenterPrivacyEntriesHooker }
                    // Security Center ships its own copy of the vendor clipboard-read overlay and is the
                    // one that actually builds it; see LbeClipboardToastHooker.
                    hook { LbeClipboardToastHooker }
                    if (processName == packageName || processName == "$packageName.cache" || processName == "$packageName.remote") {
                        hook { SecurityCenterSafetyChecksHooker }
                    }
                    if (SecurityCenterGameBoosterHooker.ownsProcess(processName)) {
                        hook { SecurityCenterGameBoosterHooker }
                    }
                    if (processName == SecurityCenterDockHost.PROCESS) {
                        hook { SecurityCenterDockHooker }
                        hook { SecurityCenterDockShortcutsHooker }
                        hook { SecurityCenterPopupHooker }
                        hook { SecurityCenterSidebarHooker }
                    }
                    // Page-only hookers. In 13.8.0-261020 every activity they patch (or that hosts
                    // the fragment they patch) is declared in the main process, and their callbacks
                    // reach no service, provider or receiver. BerserkMode, DetailedPowerData and
                    // PowerRanking stay process-wide: their static gates are also read by
                    // PerformanceModeTileService, PowerSaveService, SecSettingsSearchProvider and
                    // the security scan.
                    if (processName == packageName) {
                        hook { AospAppInfoEntryHooker }
                        hook { AospAppManagerEntryHooker }
                        hook { MoreBatteryInfoHooker }
                        hook { WarningCountdownHooker }
                        hook { AppDetailsIconLaunchHooker }
                        hook { AppDetailsActionsHooker }
                        hook { AppLinkManagementHooker }
                        hook { MoreAppInfoHooker }
                        hook { NamedApkShareHooker }
                        hook { SecurityCenterUsbInstallNetworkVerifyHooker }
                        // App Lock's ConfirmAccessControl and its PIN pad run in the main process.
                        hook { com.takekazex.hypertweak.hook.rules.securitycenter.AppLockPinScrambleHooker }
                    }
                    if (processName == packageName || processName == "$packageName.remote") {
                        hook { CarrierOfflineConfigHooker }
                    }
                }
                attachSecurityCenterHookers()
            }
        }
    }
}
