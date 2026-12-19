package com.takekazex.hypertweak.hook.rules.settings

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/**
 * Structural contract for Settings' control-center style gate (`StatusBarUtils.isForceUseControlPanel`).
 *
 * The gate is the single static `boolean(Context)` helper that reads `Settings.System` key
 * `force_use_control_panel` to decide whether to hide the `control_center_style` entry and search item.
 */
internal class ControlCenterStyleSettingsContract private constructor(
    val isForceUseControlPanel: MethodReference,
) {
    companion object {
        private const val KEY_FORCE_USE_CONTROL_PANEL = "force_use_control_panel"
        private val PARAMS = listOf("Landroid/content/Context;")

        fun resolve(index: DexOperandIndex): ControlCenterStyleSettingsContract? {
            val method = index.strings(KEY_FORCE_USE_CONTROL_PANEL)
                .singleOrNull { candidate ->
                    candidate.accessFlags and 0x8 != 0 &&
                        candidate.parameterTypes == PARAMS &&
                        candidate.returnType == "Z"
                } ?: return null
            return ControlCenterStyleSettingsContract(method)
        }
    }
}
