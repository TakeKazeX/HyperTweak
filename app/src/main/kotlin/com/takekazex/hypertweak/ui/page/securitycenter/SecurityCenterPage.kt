package com.takekazex.hypertweak.ui.page.securitycenter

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

/** Security Center hub; dense feature groups live on second-level pages for quick scanning. */
@Composable
fun SecurityCenterPage(
    onBack: () -> Unit,
    onNavigateToAppDetails: () -> Unit,
    onNavigateToSidebar: () -> Unit,
    onNavigateToBattery: () -> Unit,
    onNavigateToChecks: () -> Unit,
    onNavigateToPrivacy: () -> Unit,
) {
    val appSettings = LocalAppSettings.current
    val settingsStore = LocalAppSettingsStore.current
    var bubbleNotificationUnlock by rememberStoredSetting(PlatformSettingsKeys.KEY_SECURITY_CENTER_BUBBLE_NOTIFICATION_UNLOCK, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_SECURITY_CENTER_BUBBLE_NOTIFICATION_UNLOCK, false)
    }
    var networkAssistantIgnoreOffline by rememberStoredSetting(PlatformSettingsKeys.KEY_NETWORK_ASSISTANT_IGNORE_OFFLINE, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_NETWORK_ASSISTANT_IGNORE_OFFLINE, false)
    }
    var businessHallAdBlock by rememberStoredSetting(PlatformSettingsKeys.KEY_CONTACTS_BUSINESS_HALL_AD_BLOCK, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_CONTACTS_BUSINESS_HALL_AD_BLOCK, false)
    }
    var contactsBusinessHallIgnoreOffline by rememberStoredSetting(PlatformSettingsKeys.KEY_CONTACTS_BUSINESS_HALL_IGNORE_OFFLINE, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_CONTACTS_BUSINESS_HALL_IGNORE_OFFLINE, false)
    }

    AppScrollPage(
        title = stringResource(R.string.security_center_page_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.aosp_back),
    ) {
        MissingScopeCard("com.miui.securitycenter", "com.miui.securitycore", "com.android.contacts")

        AppSection(title = stringResource(R.string.security_center_section_modules)) {
            ArrowPreference(
                title = stringResource(R.string.security_center_app_details_section),
                summary = stringResource(R.string.security_center_app_details_menu_summary),
                onClick = onNavigateToAppDetails,
            )
            ArrowPreference(
                title = stringResource(R.string.security_center_dock_section),
                summary = stringResource(R.string.security_center_dock_menu_summary),
                onClick = onNavigateToSidebar,
            )
            ArrowPreference(
                title = stringResource(R.string.security_center_battery_section),
                summary = stringResource(R.string.security_center_battery_menu_summary),
                onClick = onNavigateToBattery,
            )
            ArrowPreference(
                title = stringResource(R.string.security_center_checks_section),
                summary = stringResource(R.string.security_center_checks_menu_summary),
                onClick = onNavigateToChecks,
            )
            ArrowPreference(
                title = stringResource(R.string.security_center_privacy_applock_title),
                summary = stringResource(R.string.security_center_privacy_applock_menu_summary),
                onClick = onNavigateToPrivacy,
            )
        }

        AppSection(title = stringResource(R.string.security_center_carrier_offline_section)) {
            SwitchPreference(
                checked = networkAssistantIgnoreOffline,
                onCheckedChange = { networkAssistantIgnoreOffline = it },
                title = stringResource(R.string.security_center_network_assistant_ignore_offline),
                summary = stringResource(R.string.security_center_carrier_offline_summary),
            )
            SwitchPreference(
                checked = contactsBusinessHallIgnoreOffline,
                onCheckedChange = { contactsBusinessHallIgnoreOffline = it },
                title = stringResource(R.string.security_center_contacts_business_hall_ignore_offline),
                summary = stringResource(R.string.security_center_carrier_offline_summary),
            )
            SwitchPreference(
                checked = businessHallAdBlock,
                onCheckedChange = { businessHallAdBlock = it },
                title = stringResource(R.string.security_center_business_hall_ad_block),
                summary = stringResource(R.string.security_center_business_hall_ad_block_summary),
            )
        }

        AppSection(title = stringResource(R.string.security_center_section_other)) {
            SwitchPreference(
                checked = appSettings.lbeClipboardToast,
                onCheckedChange = { appSettings.lbeClipboardToast = it },
                title = stringResource(R.string.tweaks_lbe_clipboard_toast_title),
                summary = stringResource(R.string.tweaks_lbe_clipboard_toast_summary),
            )
            SwitchPreference(
                checked = bubbleNotificationUnlock,
                onCheckedChange = { bubbleNotificationUnlock = it },
                title = stringResource(R.string.security_bubble_notification_unlock),
                summary = stringResource(R.string.security_bubble_notification_unlock_summary),
            )
        }
    }
}
