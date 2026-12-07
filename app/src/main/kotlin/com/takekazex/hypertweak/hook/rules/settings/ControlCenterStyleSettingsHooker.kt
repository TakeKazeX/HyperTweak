package com.takekazex.hypertweak.hook.rules.settings

import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.platform.PlatformLevel

/**
 * Keeps Settings' "Control center style" entry and search index visible when the classic style
 * unlock is enabled.
 *
 * Installed in both the Settings main process and `:remote` (search indexing).
 */
internal object ControlCenterStyleSettingsHooker : StaticHooker() {
    private const val TAG = "ControlCenterStyleSettings"
    private val enabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_CONTROL_CENTER_UNLOCK_CLASSIC_STYLE, false)
    }

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = enabled

    override fun onHook() {
        if (!PlatformLevel.isOs4) return
        val apk = hookParam.appInfo?.sourceDir ?: return
        prepareDexTargets(TAG, resolve = {
            val index = DexRuntime.operands(apk)
            val contract = ControlCenterStyleSettingsContract.resolve(index) ?: return@prepareDexTargets null
            index.method(contract.isForceUseControlPanel, classLoader)?.apply { isAccessible = true }
        }) { gate ->
            gate.hook("control_center_style:settings_gate") {
                before { param ->
                    if (generationRetired || !enabled) return@before
                    HookFailurePolicy.open(TAG, "isForceUseControlPanel", Unit) {
                        param.result = false
                    }
                }
            }
        }
    }
}
