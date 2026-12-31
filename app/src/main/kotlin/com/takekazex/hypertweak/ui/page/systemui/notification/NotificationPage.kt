package com.takekazex.hypertweak.ui.page.systemui.notification

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.NotificationIconLevel
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettings
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppDropdownPreference as OverlayDropdownPreference
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.components.scope.MissingScopeCard
import com.takekazex.hypertweak.ui.page.platform.NotificationBannerBatchSection
import com.takekazex.hypertweak.util.platform.PlatformLevel
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference

@Composable
fun NotificationPage(
    onBack: () -> Unit,
    onNavigateToNotificationHeader: () -> Unit,
    onNavigateToPinnedApps: () -> Unit,
    onNavigateToExpandedApps: () -> Unit,
    onNavigateToGroupExemptions: () -> Unit,
) {
    val appSettings = LocalAppSettings.current
    val settingsStore = LocalAppSettingsStore.current
    var barrageAnyApp by rememberStoredSetting(PlatformSettingsKeys.KEY_BARRAGE_ANY_APP, settingsStore::putBoolean) { settingsStore.getBoolean(PlatformSettingsKeys.KEY_BARRAGE_ANY_APP, false) }
    var notifMoreSettings by rememberStoredSetting(SystemUiSettingsKeys.KEY_NOTIFICATION_MORE_SETTINGS, settingsStore::putBoolean) { settingsStore.systemUi.notificationMoreSettings() }
    var notifBadge by rememberStoredSetting(SystemUiSettingsKeys.KEY_NOTIFICATION_BADGE, settingsStore::putBoolean) { settingsStore.systemUi.notificationBadge() }
    var expandGroups by rememberStoredSetting(SystemUiSettingsKeys.KEY_NOTIFICATION_EXPAND_GROUPS, settingsStore::putBoolean) { settingsStore.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_EXPAND_GROUPS, false) }
    var ungroup by rememberStoredSetting(SystemUiSettingsKeys.KEY_NOTIFICATION_UNGROUP, settingsStore::putBoolean) { settingsStore.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_UNGROUP, false) }
    var keepTogether by rememberStoredSetting(SystemUiSettingsKeys.KEY_NOTIFICATION_KEEP_TOGETHER, settingsStore::putBoolean) { settingsStore.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_KEEP_TOGETHER, false) }
    var groupConversationIcon by rememberStoredSetting(SystemUiSettingsKeys.KEY_NOTIFICATION_GROUP_CONVERSATION_ICON, settingsStore::putBoolean) { settingsStore.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_GROUP_CONVERSATION_ICON, false) }
    var notifMiniWindow by rememberStoredSetting(SystemUiSettingsKeys.KEY_NOTIFICATION_MINI_WINDOW, settingsStore::putBoolean) { settingsStore.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_MINI_WINDOW, false) }
    var notifHeadsUpBarHidden by rememberStoredSetting(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADS_UP_MINI_BAR_HIDDEN, settingsStore::putBoolean) { settingsStore.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_HEADS_UP_MINI_BAR_HIDDEN, false) }
    var notifBlockFold by rememberStoredSetting(SystemUiSettingsKeys.KEY_NOTIFICATION_BLOCK_FOLD, settingsStore::putBoolean) { settingsStore.systemUi.notificationBlockFold() }
    var iconLevel by rememberStoredSetting(SystemUiSettingsKeys.KEY_NOTIFICATION_ICON_FILTER_MODE, settingsStore::putInt) { NotificationIconLevel.normalize(settingsStore.getInt(SystemUiSettingsKeys.KEY_NOTIFICATION_ICON_FILTER_MODE, NotificationIconLevel.NATIVE)) }
    var sinkSilent by rememberStoredSetting(SystemUiSettingsKeys.KEY_NOTIFICATION_SINK_SILENT, settingsStore::putBoolean) { settingsStore.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_SINK_SILENT, false) }
    var pinnedApps by remember { mutableStateOf(settingsStore.getStringSet(SystemUiSettingsKeys.KEY_NOTIFICATION_PINNED_APPS)) }
    var expandedApps by remember { mutableStateOf(settingsStore.getStringSet(SystemUiSettingsKeys.KEY_NOTIFICATION_EXPANDED_APPS)) }
    var exemptApps by remember { mutableStateOf(settingsStore.getStringSet(PlatformSettingsKeys.KEY_FORCE_GROUP_EXEMPT_APPS)) }
    // The selection pages edit these sets while this page stays composed below them.
    LifecycleResumeEffect(settingsStore) {
        exemptApps = settingsStore.getStringSet(PlatformSettingsKeys.KEY_FORCE_GROUP_EXEMPT_APPS)
        pinnedApps = settingsStore.getStringSet(SystemUiSettingsKeys.KEY_NOTIFICATION_PINNED_APPS)
        expandedApps = settingsStore.getStringSet(SystemUiSettingsKeys.KEY_NOTIFICATION_EXPANDED_APPS)
        onPauseOrDispose {}
    }
    NotificationMenuLayout(stringResource(R.string.settings_system_ui_section_notifications), onBack) {
        MissingScopeCard("com.xiaomi.barrage")
        AppSection(title = stringResource(R.string.settings_system_ui_section_notifications)) {
            SwitchPreference(
                checked = notifMoreSettings,
                onCheckedChange = { value ->
                    notifMoreSettings = value
                },
                title = stringResource(R.string.settings_notification_more_settings_title),
                summary = stringResource(R.string.settings_notification_more_settings_summary)
            )
            SwitchPreference(
                checked = notifBadge,
                onCheckedChange = { value ->
                    notifBadge = value
                },
                title = stringResource(R.string.settings_notification_badge_title),
                summary = stringResource(R.string.settings_notification_badge_summary)
            )
            SwitchPreference(
                checked = notifMiniWindow,
                onCheckedChange = { value ->
                    notifMiniWindow = value
                },
                title = stringResource(R.string.settings_notification_mini_window_title),
                summary = stringResource(R.string.settings_notification_mini_window_summary)
            )
            SwitchPreference(
                checked = notifHeadsUpBarHidden,
                onCheckedChange = { value ->
                    notifHeadsUpBarHidden = value
                },
                title = stringResource(R.string.settings_notification_heads_up_mini_bar_hidden_title),
                summary = stringResource(R.string.settings_notification_heads_up_mini_bar_hidden_summary)
            )
            SwitchPreference(
                checked = notifBlockFold,
                onCheckedChange = { value ->
                    notifBlockFold = value
                },
                title = stringResource(R.string.settings_notification_block_fold_title),
                summary = stringResource(R.string.settings_notification_block_fold_summary)
            )
            SwitchPreference(
                checked = expandGroups,
                onCheckedChange = { expandGroups = it },
                title = stringResource(R.string.settings_notification_expand_groups_title),
                summary = stringResource(R.string.settings_notification_expand_groups_summary)
            )
            SwitchPreference(
                checked = ungroup,
                onCheckedChange = { ungroup = it },
                title = stringResource(R.string.settings_notification_ungroup_title),
                summary = stringResource(R.string.settings_notification_ungroup_summary)
            )
            if (ungroup) {
                SwitchPreference(
                    checked = keepTogether,
                    onCheckedChange = { keepTogether = it },
                    title = stringResource(R.string.settings_notification_keep_together_title),
                    summary = stringResource(R.string.settings_notification_keep_together_summary)
                )
            }
            SwitchPreference(
                checked = groupConversationIcon,
                onCheckedChange = { groupConversationIcon = it },
                title = stringResource(R.string.settings_notification_group_conversation_icon_title),
                summary = stringResource(R.string.settings_notification_group_conversation_icon_summary)
            )
            ArrowPreference(
                title = stringResource(R.string.settings_notification_group_exemptions_title),
                summary = if (exemptApps.isEmpty()) {
                    stringResource(R.string.settings_notification_group_exemptions_summary)
                } else {
                    pluralStringResource(R.plurals.app_selection_count, exemptApps.size, exemptApps.size)
                },
                onClick = onNavigateToGroupExemptions
            )
            ArrowPreference(
                title = stringResource(R.string.settings_notification_pinned_apps_title),
                summary = if (pinnedApps.isEmpty()) {
                    stringResource(R.string.app_selection_none)
                } else {
                    pluralStringResource(R.plurals.app_selection_count, pinnedApps.size, pinnedApps.size)
                },
                onClick = onNavigateToPinnedApps
            )
            ArrowPreference(
                title = stringResource(R.string.settings_notification_expanded_apps_title),
                summary = if (expandedApps.isEmpty()) {
                    stringResource(R.string.app_selection_none)
                } else {
                    pluralStringResource(R.plurals.app_selection_count, expandedApps.size, expandedApps.size)
                },
                onClick = onNavigateToExpandedApps
            )
            SwitchPreference(
                checked = sinkSilent,
                onCheckedChange = { sinkSilent = it },
                title = stringResource(R.string.settings_notification_sink_silent_title),
                summary = stringResource(R.string.settings_notification_sink_silent_summary)
            )
            val iconLevelLabels = NotificationIconLevel.OPTIONS.map { stringResource(notificationIconLevelLabel(it)) }
            val iconLevelIndex = NotificationIconLevel.OPTIONS.indexOf(iconLevel).coerceAtLeast(0)
            OverlayDropdownPreference(
                title = stringResource(R.string.notification_icon_threshold_title),
                summary = iconLevelLabels[iconLevelIndex],
                showValue = false,
                items = iconLevelLabels,
                selectedIndex = iconLevelIndex,
                onSelectedIndexChange = { index ->
                    iconLevel = NotificationIconLevel.OPTIONS[index]
                }
            )
        }

        NotificationBannerBatchSection()

        AppSection(title = stringResource(R.string.home_scope_barrage)) {
            SwitchPreference(
                checked = barrageAnyApp,
                onCheckedChange = { enabled ->
                    barrageAnyApp = enabled
                },
                title = stringResource(R.string.settings_barrage_any_app_title),
                summary = stringResource(R.string.settings_barrage_any_app_summary),
            )
        }

        if (PlatformLevel.isOs4) {
            AppSection(title = stringResource(R.string.settings_system_ui_section_notification_shade)) {
                SwitchPreference(
                    checked = appSettings.notificationHeaderClockSeconds,
                    onCheckedChange = { appSettings.notificationHeaderClockSeconds = it },
                    title = stringResource(R.string.settings_notification_header_clock_seconds_title),
                    summary = stringResource(R.string.settings_notification_header_clock_seconds_summary)
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_notification_header_options_title),
                    summary = stringResource(R.string.settings_notification_header_options_summary),
                    onClick = onNavigateToNotificationHeader
                )
                SwitchPreference(
                    checked = appSettings.notificationMonetTextColor,
                    onCheckedChange = { appSettings.notificationMonetTextColor = it },
                    title = stringResource(R.string.settings_notification_monet_text_color_title),
                    summary = stringResource(R.string.settings_notification_monet_text_color_summary)
                )
                SwitchPreference(
                    checked = appSettings.notificationAbsoluteTime,
                    onCheckedChange = { appSettings.notificationAbsoluteTime = it },
                    title = stringResource(R.string.settings_notification_absolute_time_title),
                    summary = stringResource(R.string.settings_notification_absolute_time_summary)
                )
                SwitchPreference(
                    checked = appSettings.notificationFontWeight,
                    onCheckedChange = { appSettings.notificationFontWeight = it },
                    title = stringResource(R.string.settings_notification_font_weight_title),
                    summary = stringResource(R.string.settings_notification_font_weight_summary)
                )
            }
        }

    }
}

@Composable
fun MediaCardPage(
    onBack: () -> Unit,
) {
    val appSettings = LocalAppSettings.current
    NotificationMenuLayout(stringResource(R.string.settings_system_ui_section_media), onBack) {
        if (PlatformLevel.isOs4) {
            AppSection(title = stringResource(R.string.settings_system_ui_section_media)) {
                val carouselStyle = appSettings.mediaCardCarouselStyle
                OverlayDropdownPreference(
                    title = stringResource(R.string.settings_media_card_carousel_title),
                    summary = stringResource(R.string.settings_media_card_carousel_summary),
                    items = listOf(
                        stringResource(R.string.settings_media_card_single),
                        stringResource(R.string.settings_media_card_aosp),
                        stringResource(R.string.settings_media_card_hyperos),
                    ),
                    selectedIndex = if (carouselStyle in 0..2) carouselStyle else if (appSettings.mediaCardSwipe) 1 else 0,
                    onSelectedIndexChange = { appSettings.mediaCardCarouselStyle = it }
                )
                // Media cards: remove the source app icon overlaid on the cover corner, in
                // both the notification shade and the island. The render chains are OS4.
                SwitchPreference(
                    checked = appSettings.mediaCardHideAppIcon,
                    onCheckedChange = { appSettings.mediaCardHideAppIcon = it },
                    title = stringResource(R.string.settings_media_hide_app_icon_title),
                    summary = stringResource(R.string.settings_media_hide_app_icon_summary)
                )
                // Media cards: hide the device-switch button (shade + island + plugin main
                // card).
                SwitchPreference(
                    checked = appSettings.mediaCardHideDeviceSwitch,
                    onCheckedChange = { appSettings.mediaCardHideDeviceSwitch = it },
                    title = stringResource(R.string.settings_media_hide_device_switch_title),
                    summary = stringResource(R.string.settings_media_hide_device_switch_summary)
                )
            }
        }

    }
}

@Composable
private fun NotificationMenuLayout(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val scroll = rememberSaveable(saver = androidx.compose.foundation.ScrollState.Saver) { androidx.compose.foundation.ScrollState(0) }
    AppScrollPage(
        title = title,
        onBack = onBack,
        backContentDescription = stringResource(R.string.settings_system_ui_back),
        scrollState = scroll,
    ) {
        content()
    }
}

internal fun notificationIconLevelLabel(level: Int): Int = when (level) {
    NotificationIconLevel.HIDE_MIN -> R.string.notification_icon_level_hide_min
    NotificationIconLevel.HIDE_LOW -> R.string.notification_icon_level_hide_low
    NotificationIconLevel.HIGH_ONLY -> R.string.notification_icon_level_high_only
    else -> R.string.notification_icon_level_native
}
