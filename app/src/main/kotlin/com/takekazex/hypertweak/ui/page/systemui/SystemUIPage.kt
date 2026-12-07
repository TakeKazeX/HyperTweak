package com.takekazex.hypertweak.ui.page.systemui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettings
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import com.takekazex.hypertweak.ui.components.scope.MissingScopeCard
import com.takekazex.hypertweak.util.platform.PlatformLevel

/**
 * System UI hub (Features tab → System UI). Major subsystems (Super Island, Notifications,
 * Media Cards, Lockscreen, Control Center, Volume Panel, Navigation Bar, Status Bar Icons,
 * Privacy Indicator) live on dedicated second-level pages so this screen stays concise and easy
 * to browse.
 */
@Composable
fun SystemUIPage(
    onBack: () -> Unit,
    onNavigateToSuperIsland: () -> Unit,
    onNavigateToNotifications: () -> Unit,
    onNavigateToMediaCard: () -> Unit,
    onNavigateToLockscreen: () -> Unit,
    onNavigateToControlCenter: () -> Unit,
    onNavigateToVolumePanel: () -> Unit,
    onNavigateToNavigationBar: () -> Unit,
    onNavigateToIconTuner: () -> Unit,
    onNavigateToPrivacyIndicator: () -> Unit,
) {
    val appSettings = LocalAppSettings.current
    val settingsStore = LocalAppSettingsStore.current
    var freeformBlur by rememberStoredSetting(PlatformSettingsKeys.KEY_FREEFORM_BLUR_TRANSITION, settingsStore::putBoolean) {
        settingsStore.platform.freeformBlurTransition()
    }

    AppScrollPage(
        title = stringResource(R.string.settings_system_ui),
        onBack = onBack,
        backContentDescription = stringResource(R.string.settings_system_ui_back),
    ) {
        MissingScopeCard("com.android.systemui", "system", "com.miui.aod", "com.android.settings", "com.lbe.security.miui")

        AppSection(title = stringResource(R.string.system_ui_section_notifications_island)) {
            ArrowPreference(
                title = stringResource(R.string.tweaks_focus_notification_title),
                summary = stringResource(R.string.tweaks_super_island_summary),
                onClick = onNavigateToSuperIsland,
            )
            ArrowPreference(
                title = stringResource(R.string.settings_system_ui_section_notifications),
                summary = stringResource(R.string.notification_menu_summary),
                onClick = onNavigateToNotifications,
            )
            if (PlatformLevel.isOs4) {
                ArrowPreference(
                    title = stringResource(R.string.settings_system_ui_section_media),
                    summary = stringResource(R.string.media_card_menu_summary),
                    onClick = onNavigateToMediaCard,
                )
            }
        }

        AppSection(title = stringResource(R.string.system_ui_section_modules)) {
            ArrowPreference(
                title = stringResource(R.string.settings_system_ui_section_lockscreen),
                summary = stringResource(R.string.system_ui_lockscreen_menu_summary),
                onClick = onNavigateToLockscreen,
            )
            ArrowPreference(
                title = stringResource(R.string.tweaks_control_center_title),
                summary = stringResource(R.string.system_ui_control_center_menu_summary),
                onClick = onNavigateToControlCenter,
            )
            if (PlatformLevel.isOs4) {
                ArrowPreference(
                    title = stringResource(R.string.volume_panel_section),
                    summary = stringResource(R.string.system_ui_volume_panel_menu_summary),
                    onClick = onNavigateToVolumePanel,
                )
            }
            ArrowPreference(
                title = stringResource(R.string.tweaks_navigation_bar_title),
                summary = stringResource(R.string.system_ui_navigation_bar_menu_summary),
                onClick = onNavigateToNavigationBar,
            )
        }

        AppSection(title = stringResource(R.string.settings_system_ui_section_status_bar)) {
            ArrowPreference(
                title = stringResource(R.string.settings_icon_tuner),
                summary = stringResource(R.string.settings_icon_tuner_summary),
                onClick = onNavigateToIconTuner,
            )
            ArrowPreference(
                title = stringResource(R.string.settings_privacy_indicator),
                summary = stringResource(R.string.settings_privacy_indicator_summary),
                onClick = onNavigateToPrivacyIndicator,
            )
            if (PlatformLevel.isOs4) {
                SwitchPreference(
                    checked = appSettings.statusBarClockSeconds,
                    onCheckedChange = { appSettings.statusBarClockSeconds = it },
                    title = stringResource(R.string.settings_status_bar_clock_seconds_title),
                    summary = stringResource(R.string.settings_status_bar_clock_seconds_summary),
                )
            }
        }

        AppSection(title = stringResource(R.string.settings_system_ui_section_general)) {
            SwitchPreference(
                checked = appSettings.immediateMonetRefresh,
                onCheckedChange = { appSettings.immediateMonetRefresh = it },
                title = stringResource(R.string.settings_immediate_monet_refresh),
                summary = stringResource(R.string.settings_immediate_monet_refresh_summary),
            )
            SwitchPreference(
                checked = freeformBlur,
                onCheckedChange = { freeformBlur = it },
                title = stringResource(R.string.settings_freeform_blur_title),
                summary = stringResource(R.string.settings_freeform_blur_summary),
            )
        }
    }
}
