package com.takekazex.hypertweak.hook.bootstrap

import com.takekazex.hypertweak.hook.base.BaseHooker
import com.takekazex.hypertweak.hook.base.ModuleContext
import com.takekazex.hypertweak.hook.rules.ime.AospImeConfig
import com.takekazex.hypertweak.hook.rules.ime.AospImeHooker
import com.takekazex.hypertweak.hook.rules.ime.ImeServiceProcess

/** Shared lifecycle stays in HookEntry; each host owns its own installation plan. */
internal object PackageHookPlan {
    fun steps(packageName: String, processName: String, selectedIme: Boolean = false): List<HookStep> = buildList {
        if (packageName in com.takekazex.hypertweak.settings.contract.AivsPathPolicy.packages) {
            hook { com.takekazex.hypertweak.hook.rules.shared.AivsDirectoryHooker }
        }
        if (packageName == com.takekazex.hypertweak.settings.contract.CommunitySettings.PACKAGE) {
            hook { com.takekazex.hypertweak.hook.rules.community.CommunityHooker }
        }
        if (packageName == com.takekazex.hypertweak.settings.contract.MarketSettingsKeys.PACKAGE && processName == packageName) {
            hook { com.takekazex.hypertweak.hook.rules.market.MarketHooker }
        }
        if (packageName == com.takekazex.hypertweak.settings.contract.FlipSettingsKeys.PACKAGE && processName == packageName) {
            hook { com.takekazex.hypertweak.hook.rules.flip.FlipHomeAllAppsHooker }
        }
        if (selectedIme) hook { AospImeHooker }
        if (packageName == com.takekazex.hypertweak.settings.contract.OtaNotificationReplay.VIEWER && processName == packageName) {
            hook { com.takekazex.hypertweak.hook.rules.htmlviewer.OtaNotificationReplayHooker }
        }
        addAll(SystemUiHookPlan.steps(packageName, processName))
        addAll(SettingsAppHookPlan.steps(packageName, processName))
        addAll(SecurityCenterHookPlan.steps(packageName, processName))
        addAll(LauncherCompanionHookPlan.steps(packageName, processName))
        addAll(AndroidAppHookPlan.steps(packageName, processName))
        addAll(ServiceAppHookPlan.steps(packageName, processName))
    }

    /**
     * Splits heavy hosts into synchronous ultra-early steps and background cold-start steps.
     * Returns null for lightweight packages whose full plan runs synchronously.
     */
    fun coldStartSplit(context: ModuleContext): Pair<List<HookStep>, List<HookStep>>? {
        val (early, deferred) = when (context.packageName) {
            "com.android.systemui" ->
                SystemUiHookPlan.earlySteps(context.packageName) to
                    SystemUiHookPlan.deferredSteps(context.packageName, context.processName)
            "com.android.settings" ->
                SettingsAppHookPlan.earlySteps(context.packageName, context.processName) to
                    SettingsAppHookPlan.deferredSteps(context.packageName, context.processName)
            "com.miui.securitycenter" ->
                SecurityCenterHookPlan.earlySteps(context.packageName, context.processName) to
                    SecurityCenterHookPlan.deferredSteps(context.packageName, context.processName)
            else -> return null
        }
        return if (deferred.isEmpty()) null else early to deferred
    }

    fun attach(context: ModuleContext, installIcons: () -> Unit, attach: (BaseHooker) -> Unit) {
        val selectedIme = AospImeConfig.shouldHookImePackage(context.packageName) &&
            ImeServiceProcess.hosts(context.packageName, context.processName)
        attachSteps(steps(context.packageName, context.processName, selectedIme), installIcons, attach)
    }

    fun attachSteps(steps: List<HookStep>, installIcons: () -> Unit, attach: (BaseHooker) -> Unit) {
        for (step in steps) {
            when (step) {
                is HookStep.Install<*> -> attach(step.create())
                HookStep.Icons -> installIcons()
            }
        }
    }
}
