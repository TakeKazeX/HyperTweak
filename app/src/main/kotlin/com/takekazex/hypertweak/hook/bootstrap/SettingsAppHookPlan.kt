package com.takekazex.hypertweak.hook.bootstrap

import com.takekazex.hypertweak.hook.rules.module.RestartBroadcastHooker
import com.takekazex.hypertweak.hook.rules.module.SettingsHooker
import com.takekazex.hypertweak.hook.rules.settings.AdaptiveRefreshSettingsHooker
import com.takekazex.hypertweak.hook.rules.settings.AonGestureSettingsHooker
import com.takekazex.hypertweak.hook.rules.settings.BluetoothPluginHooker
import com.takekazex.hypertweak.hook.rules.settings.ChannelKeyguardToggleHooker
import com.takekazex.hypertweak.hook.rules.settings.GlobalSettingsInterfaceHooker
import com.takekazex.hypertweak.hook.rules.settings.GoogleServicesSettingsHooker
import com.takekazex.hypertweak.hook.rules.settings.HyperOsAiEntriesHooker
import com.takekazex.hypertweak.hook.rules.settings.NotificationBadgeSettingsHooker
import com.takekazex.hypertweak.hook.rules.settings.NotificationMoreSettingsHooker
import com.takekazex.hypertweak.hook.rules.settings.SpatialAudioHooker
import com.takekazex.hypertweak.hook.rules.settings.VisualPerceptionSettingsHooker
import com.takekazex.hypertweak.hook.rules.system.AdaptiveRefreshRuntimeHooker
import com.takekazex.hypertweak.hook.rules.system.PasskeyHooker
import com.takekazex.hypertweak.hook.rules.systemui.aod.AODHooker

/** Host-owned installation order; factories run only when the caller installs the plan. */
internal object SettingsAppHookPlan {
    /**
     * Early hooks that flip static MIUI build/capability flags or register restart receivers
     * before Settings classes and services initialize. Remaining page/fragment hooks attach
     * in parallel on `HT-ColdAttach`.
     */
    private val EARLY_TARGETS = setOf(
        com.takekazex.hypertweak.hook.rules.settings.ExperimentalSettingsRefreshHooker::class.java,
        GlobalSettingsInterfaceHooker::class.java,
        RestartBroadcastHooker::class.java,
        AODHooker::class.java,
        AdaptiveRefreshSettingsHooker::class.java,
    )

    fun earlySteps(packageName: String, processName: String): List<HookStep> =
        steps(packageName, processName).filter { it is HookStep.Install<*> && it.target in EARLY_TARGETS }

    fun deferredSteps(packageName: String, processName: String): List<HookStep> =
        steps(packageName, processName).filterNot { it is HookStep.Install<*> && it.target in EARLY_TARGETS }

    fun steps(packageName: String, processName: String): List<HookStep> = buildList {
        when (packageName) {
            "com.android.settings" -> {
                // `:remote` hosts only services, receivers and WifiProvider (no activities), so
                // page/fragment-only hooks install in the main process. Hooks on static helpers,
                // preference controllers or credential/system classes stay in both processes,
                // because RemoteSearchService and CredentialsUpdateService may reach them there.
                val main = processName == packageName
                // Flip Settings' process-local MIUI build flags before its own classes initialize.
                if (main) hook { com.takekazex.hypertweak.hook.rules.settings.ExperimentalSettingsRefreshHooker }
                hook { GlobalSettingsInterfaceHooker }
                hook { RestartBroadcastHooker }
                if (main) hook { SettingsHooker }
                if (main) hook { com.takekazex.hypertweak.hook.rules.settings.RouterAdminBrowserHooker }
                hook { AODHooker }
                hook { PasskeyHooker }
                // The Bluetooth extension is loaded by Settings, so its UI hook must be
                // attached in this process as well as the Bluetooth service process.
                if (main) hook { BluetoothPluginHooker }
                hook { SpatialAudioHooker() }
                hook { VisualPerceptionSettingsHooker }
                // Experimental: link the orphaned 左右挥手 / 隔空暂停或播放 pages into the AON
                // 隔空手势 landing list (stock ROM never references those fragments).
                if (main) hook { AonGestureSettingsHooker }
                // 自适应刷新率Pro (Mimotion PWM): force ro.display.enable_pwm_switch so the
                // 显示与亮度 mimotion_pwm_enable row is not removed by MiuiDisplaySettings on
                // builds where the vendor prop is unset (see AdaptiveRefreshRuntimeHooker).
                hook { AdaptiveRefreshSettingsHooker }
                // Reveal the per-channel 锁屏通知（allow_keyguard）switch in the notification channel
                // page; only effective when the SystemUI-side lockscreen-all-notifications hook is on.
                if (main) hook { ChannelKeyguardToggleHooker }
                // Reveal + wire up the channel page's importance drop-down and badge checkbox
                // (HyperOS ships both as shells with no write-back listener).
                if (main) hook { NotificationMoreSettingsHooker }
                if (main) hook { NotificationBadgeSettingsHooker }
                // Restore Settings' own Google services home-page header on domestic builds.
                if (main) hook { GoogleServicesSettingsHooker }
                if (main) hook { com.takekazex.hypertweak.hook.rules.settings.OtaNotificationRelayHooker }
                // Reveal the 小米澎湃AI page's 端侧大模型 / Gemini rows through the shared dispatcher.
                hook { HyperOsAiEntriesHooker }
                // Wi-Fi details, saved-network entry, and quick actions.
                if (main) hook { com.takekazex.hypertweak.hook.rules.settings.WifiDetailsHooker }
                if (main) hook { com.takekazex.hypertweak.hook.rules.settings.WifiPasswordShareHooker }
                // Network acceleration lists every launcher app.
                if (main) hook { com.takekazex.hypertweak.hook.rules.settings.LinkTurboAppsHooker }
                // The screen timeout keeps "Never" on OLED panels.
                if (main) hook { com.takekazex.hypertweak.hook.rules.settings.NeverScreenTimeoutHooker }
                // Classic / new Control Center style entry and search index visibility.
                hook { com.takekazex.hypertweak.hook.rules.settings.ControlCenterStyleSettingsHooker }
            }
        }
    }
}
