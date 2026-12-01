package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

/**
 * Hides the control-center Edit button through [MainPanelContentHider]. The host already answers
 * false in compact, horizontal, wide-fold-compact, edit mode and super power save.
 *
 * The button is the only visible way into the control-center edit mode, so hiding it also hides
 * the entry to the module's card editor; the settings page says so.
 */
class ControlCenterEditButtonHooker : MainPanelContentHider(
    tag = "ControlCenterEditButton",
    content = "miui.systemui.controlcenter.panel.main.qs.EditButtonController"
) {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    override val settingHidden by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_HIDE_EDIT_BUTTON, false)
    }
}
