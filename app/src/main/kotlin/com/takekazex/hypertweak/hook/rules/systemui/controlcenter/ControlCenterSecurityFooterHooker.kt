package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

/**
 * Hides the control-center security disclosure ("Network may be monitored", VPN, device
 * management, parental controls) through [MainPanelContentHider].
 *
 * `SecurityFooterController.handleRefreshState()` computes its own `isVisible`; `setVisible(Z)`
 * redistributes through the same `distributePanels$default` / `handleNotifyChanged$default` pair,
 * so a host-side state change also passes through the hooked `available(Z)`.
 */
class ControlCenterSecurityFooterHooker : MainPanelContentHider(
    tag = "ControlCenterSecurityFooter",
    content = "miui.systemui.controlcenter.panel.main.security.SecurityFooterController"
) {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    override val settingHidden by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_CC_HIDE_SECURITY_FOOTER, false)
    }
}
