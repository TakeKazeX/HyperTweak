package com.takekazex.hypertweak.ui.page.launcher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.BackGestureKeys
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppDropdownPreference as OverlayDropdownPreference
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import com.takekazex.hypertweak.ui.components.scope.MissingScopeCard
import com.takekazex.hypertweak.util.platform.PlatformLevel

/** Recent-task tweaks second-level page (System Launcher → Recents). */
@Composable
fun LauncherRecentsPage(onBack: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    var hideRecentsClearButton by rememberStoredSetting(PlatformSettingsKeys.KEY_HIDE_RECENTS_CLEAR_BUTTON, settingsStore::putBoolean) {
        settingsStore.launcher.hideRecentsClearButton()
    }
    var recentsHaptic by rememberSaveable { mutableStateOf(settingsStore.launcher.recentsCardHaptic()) }
    var recentsHideStatusBar by rememberStoredSetting(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HIDE_STATUS_BAR, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HIDE_STATUS_BAR, false)
    }
    var recentsShowStatusBar by rememberStoredSetting(BackGestureKeys.KEY_RECENTS_SHOW_STATUS_BAR, settingsStore::putBoolean) {
        settingsStore.getBoolean(BackGestureKeys.KEY_RECENTS_SHOW_STATUS_BAR, false)
    }
    var recentsHeaderCenter by rememberStoredSetting(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_CENTER, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_CENTER, false)
    }
    var recentsHeaderHideIcon by rememberStoredSetting(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_ICON, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_ICON, false)
    }
    var recentsHeaderHideTitle by rememberStoredSetting(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_TITLE, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_TITLE, false)
    }

    AppScrollPage(
        title = stringResource(R.string.settings_launcher_recents_section),
        onBack = onBack,
        backContentDescription = stringResource(R.string.icon_back),
    ) {
        MissingScopeCard("com.miui.home")

        AppSection(title = stringResource(R.string.settings_launcher_recents_section)) {
            SwitchPreference(
                checked = hideRecentsClearButton,
                onCheckedChange = { hideRecentsClearButton = it },
                title = stringResource(R.string.settings_recents_clear_button_title),
                summary = stringResource(R.string.settings_recents_clear_button_summary),
            )
            if (PlatformLevel.isOs4) {
                SwitchPreference(
                    checked = recentsHaptic,
                    onCheckedChange = {
                        recentsHaptic = it
                        settingsStore.putBoolean(PlatformSettingsKeys.KEY_RECENTS_CARD_HAPTIC, it)
                    },
                    title = stringResource(R.string.settings_recents_card_haptic_title),
                    summary = stringResource(R.string.settings_recents_card_haptic_summary),
                )
                OverlayDropdownPreference(
                    title = stringResource(R.string.settings_recents_hide_status_bar_title),
                    summary = stringResource(R.string.settings_recents_hide_status_bar_summary),
                    items = listOf(
                        stringResource(R.string.recents_status_bar_system),
                        stringResource(R.string.recents_status_bar_show),
                        stringResource(R.string.recents_status_bar_hide),
                    ),
                    selectedIndex = if (recentsHideStatusBar) 2 else if (recentsShowStatusBar) 1 else 0,
                    onSelectedIndexChange = { index ->
                        if (index != 1 && recentsShowStatusBar) recentsShowStatusBar = false
                        if (index != 2 && recentsHideStatusBar) recentsHideStatusBar = false
                        if (index == 1) recentsShowStatusBar = true
                        if (index == 2) recentsHideStatusBar = true
                    },
                )
                SwitchPreference(
                    checked = recentsHeaderCenter,
                    onCheckedChange = { recentsHeaderCenter = it },
                    title = stringResource(R.string.settings_recents_header_center_title),
                    summary = stringResource(R.string.settings_recents_header_center_summary),
                )
                SwitchPreference(
                    checked = recentsHeaderHideIcon,
                    onCheckedChange = { recentsHeaderHideIcon = it },
                    title = stringResource(R.string.settings_recents_header_hide_icon_title),
                    summary = stringResource(R.string.settings_recents_header_hide_icon_summary),
                )
                SwitchPreference(
                    checked = recentsHeaderHideTitle,
                    onCheckedChange = { recentsHeaderHideTitle = it },
                    title = stringResource(R.string.settings_recents_header_hide_title_title),
                    summary = stringResource(R.string.settings_recents_header_hide_title_summary),
                )
            }
        }
    }
}

/** Predictive back gesture second-level page (System Launcher → Back gesture). */
@Composable
fun LauncherBackGesturePage(onBack: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    val context = LocalContext.current
    val upstreamInstalled = com.takekazex.hypertweak.ui.effect.rememberUpstreamBackGestureInstalled()
    val backOptionsAvailable = upstreamInstalled == false
    val upstreamOpenFailed = stringResource(R.string.back_gesture_upstream_open_failed)

    var backGestureEnabled by rememberStoredSetting(BackGestureKeys.KEY_BACK_GESTURE_ENABLED, settingsStore::putBoolean) {
        settingsStore.backGesture.backGestureBoolean(BackGestureKeys.KEY_BACK_GESTURE_ENABLED, false)
    }
    var hyperosIndicator by rememberSaveable { mutableStateOf(settingsStore.getBoolean(BackGestureKeys.KEY_BACK_GESTURE_HYPEROS_INDICATOR, false)) }
    var indicatorBlur by rememberSaveable { mutableStateOf(settingsStore.getBoolean(BackGestureKeys.KEY_BACK_GESTURE_INDICATOR_BLUR, false)) }
    var hapticsDisabled by rememberSaveable { mutableStateOf(settingsStore.getBoolean(BackGestureKeys.KEY_BACK_GESTURE_HAPTICS_DISABLED, false)) }
    var hyperosHaptics by rememberSaveable { mutableStateOf(settingsStore.getBoolean(BackGestureKeys.KEY_BACK_GESTURE_HYPEROS_HAPTICS, false)) }
    var enhancedHaptics by rememberStoredSetting(BackGestureKeys.KEY_BACK_GESTURE_ENHANCED_HAPTICS, settingsStore::putBoolean) {
        settingsStore.getBoolean(BackGestureKeys.KEY_BACK_GESTURE_ENHANCED_HAPTICS, false)
    }
    var slideAnimation by rememberStoredSetting(BackGestureKeys.KEY_BACK_GESTURE_SLIDE_ANIMATION, settingsStore::putBoolean) {
        settingsStore.getBoolean(BackGestureKeys.KEY_BACK_GESTURE_SLIDE_ANIMATION, false)
    }
    var crossActivityWallpaper by rememberStoredSetting(BackGestureKeys.KEY_BACK_GESTURE_CROSS_ACTIVITY_WALLPAPER, settingsStore::putBoolean) {
        settingsStore.getBoolean(BackGestureKeys.KEY_BACK_GESTURE_CROSS_ACTIVITY_WALLPAPER, false)
    }
    var crossTaskWallpaper by rememberStoredSetting(BackGestureKeys.KEY_BACK_GESTURE_CROSS_TASK_WALLPAPER, settingsStore::putBoolean) {
        settingsStore.getBoolean(BackGestureKeys.KEY_BACK_GESTURE_CROSS_TASK_WALLPAPER, false)
    }
    var fullscreenDirectBack by rememberStoredSetting(BackGestureKeys.KEY_FULLSCREEN_DIRECT_BACK, settingsStore::putBoolean) {
        settingsStore.getBoolean(BackGestureKeys.KEY_FULLSCREEN_DIRECT_BACK, false)
    }
    var statusBarFollow by rememberSaveable { mutableStateOf(settingsStore.getBoolean(BackGestureKeys.KEY_STATUS_BAR_FOLLOW, false)) }
    var homePreview by rememberSaveable { mutableStateOf(settingsStore.getBoolean(BackGestureKeys.KEY_RETURN_HOME_ICON_PREVIEW, false)) }

    AppScrollPage(
        title = stringResource(R.string.back_gesture_section),
        onBack = onBack,
        backContentDescription = stringResource(R.string.icon_back),
    ) {
        MissingScopeCard("com.miui.home", "com.android.systemui", "system")

        if (PlatformLevel.isOs4) {
            AppSection(title = stringResource(R.string.back_gesture_section)) {
                SwitchPreference(
                    title = stringResource(R.string.back_gesture_enabled_title),
                    summary = stringResource(
                        if (upstreamInstalled == true) R.string.back_gesture_upstream_summary
                        else R.string.back_gesture_enabled_summary,
                    ),
                    checked = backGestureEnabled,
                    enabled = backOptionsAvailable,
                    onCheckedChange = { backGestureEnabled = it },
                )
                if (upstreamInstalled == true) {
                    ArrowPreference(
                        title = stringResource(R.string.back_gesture_open_upstream),
                        summary = stringResource(R.string.back_gesture_open_upstream_summary),
                        onClick = {
                            if (!com.takekazex.hypertweak.util.platform.UpstreamBackGesture.openSettings(context)) {
                                android.widget.Toast.makeText(context, upstreamOpenFailed, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                }
                SwitchPreference(
                    title = stringResource(R.string.back_status_bar_follow),
                    summary = stringResource(R.string.back_status_bar_follow_summary),
                    checked = statusBarFollow,
                    enabled = backOptionsAvailable && backGestureEnabled,
                    onCheckedChange = { statusBarFollow = it; settingsStore.putBoolean(BackGestureKeys.KEY_STATUS_BAR_FOLLOW, it) },
                )
                SwitchPreference(
                    title = stringResource(R.string.back_home_preview),
                    summary = stringResource(R.string.back_home_preview_summary),
                    checked = homePreview,
                    enabled = backOptionsAvailable && backGestureEnabled,
                    onCheckedChange = { homePreview = it; settingsStore.putBoolean(BackGestureKeys.KEY_RETURN_HOME_ICON_PREVIEW, it) },
                )
                OverlayDropdownPreference(
                    title = stringResource(R.string.fullscreen_back_behavior_title),
                    summary = stringResource(
                        if (fullscreenDirectBack) R.string.fullscreen_back_direct_summary
                        else R.string.fullscreen_back_show_bars_summary,
                    ),
                    items = listOf(
                        stringResource(R.string.fullscreen_back_show_bars),
                        stringResource(R.string.fullscreen_back_direct),
                    ),
                    selectedIndex = if (fullscreenDirectBack) 1 else 0,
                    enabled = backOptionsAvailable && backGestureEnabled,
                    onSelectedIndexChange = { fullscreenDirectBack = it == 1 },
                )
                OverlayDropdownPreference(
                    title = stringResource(R.string.back_indicator_style_title),
                    items = listOf("AOSP", "HyperOS", stringResource(R.string.back_indicator_material_title)),
                    selectedIndex = if (!hyperosIndicator) 0 else if (indicatorBlur) 2 else 1,
                    enabled = backOptionsAvailable && backGestureEnabled,
                    onSelectedIndexChange = {
                        hyperosIndicator = it != 0
                        indicatorBlur = it == 2
                        settingsStore.backGesture.putBackGestureAppearance(
                            mapOf(
                                BackGestureKeys.KEY_BACK_GESTURE_HYPEROS_INDICATOR to hyperosIndicator,
                                BackGestureKeys.KEY_BACK_GESTURE_INDICATOR_BLUR to indicatorBlur,
                            ),
                        )
                    },
                )
                OverlayDropdownPreference(
                    title = stringResource(R.string.haptic_feedback_effect_title),
                    items = listOf("AOSP", "HyperOS", stringResource(R.string.back_gesture_haptics_none)),
                    selectedIndex = if (hapticsDisabled) 2 else if (hyperosHaptics) 1 else 0,
                    enabled = backOptionsAvailable && backGestureEnabled,
                    onSelectedIndexChange = {
                        hapticsDisabled = it == 2
                        if (!hapticsDisabled) hyperosHaptics = it == 1
                        settingsStore.backGesture.putBackGestureAppearance(
                            mapOf(
                                BackGestureKeys.KEY_BACK_GESTURE_HAPTICS_DISABLED to hapticsDisabled,
                                BackGestureKeys.KEY_BACK_GESTURE_HYPEROS_HAPTICS to hyperosHaptics,
                            ),
                        )
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.hyperos_haptics_enhanced_title),
                    summary = stringResource(
                        if (hyperosHaptics) R.string.hyperos_haptics_enhanced_summary
                        else R.string.hyperos_haptics_enhanced_disabled_summary,
                    ),
                    checked = enhancedHaptics,
                    enabled = backOptionsAvailable && backGestureEnabled && hyperosHaptics && !hapticsDisabled,
                    onCheckedChange = { enhancedHaptics = it },
                )
                SwitchPreference(
                    title = stringResource(R.string.hyperos_slide_animation_title),
                    summary = stringResource(R.string.hyperos_slide_animation_summary),
                    checked = slideAnimation,
                    enabled = backOptionsAvailable && backGestureEnabled,
                    onCheckedChange = { slideAnimation = it },
                )
                SwitchPreference(
                    title = stringResource(R.string.back_cross_activity_wallpaper_title),
                    summary = stringResource(R.string.back_cross_activity_wallpaper_summary),
                    checked = crossActivityWallpaper,
                    enabled = backOptionsAvailable && backGestureEnabled,
                    onCheckedChange = { crossActivityWallpaper = it },
                )
                SwitchPreference(
                    title = stringResource(R.string.back_cross_task_wallpaper_title),
                    summary = stringResource(R.string.back_cross_task_wallpaper_summary),
                    checked = crossTaskWallpaper,
                    enabled = backOptionsAvailable && backGestureEnabled,
                    onCheckedChange = { crossTaskWallpaper = it },
                )
            }
        }
    }
}
