package com.takekazex.hypertweak.ui.page.systemui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.AppVolumePercentColor
import com.takekazex.hypertweak.settings.contract.BottomCornerAction
import com.takekazex.hypertweak.settings.contract.BottomCornerActions
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.settings.contract.TileStateMessageDuration
import com.takekazex.hypertweak.ui.app.LocalAppSettings
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppDropdownPreference as OverlayDropdownPreference
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import com.takekazex.hypertweak.ui.components.scope.MissingScopeCard
import com.takekazex.hypertweak.ui.components.slider.rememberSliderEdit
import com.takekazex.hypertweak.ui.page.systemui.controlcenter.TileStateMessageDurationDialog
import com.takekazex.hypertweak.util.platform.PlatformLevel
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Lockscreen & AOD second-level page (System UI → Lockscreen). */
@Composable
fun SystemUiLockscreenPage(
    onBack: () -> Unit,
    onNavigateToAodIcons: () -> Unit,
    onNavigateToChargingDetail: () -> Unit,
    onNavigateToLockscreenBottomText: () -> Unit,
) {
    val appSettings = LocalAppSettings.current
    val settingsStore = LocalAppSettingsStore.current
    var lockscreenScramblePin by rememberStoredSetting(SystemUiSettingsKeys.KEY_LOCKSCREEN_SCRAMBLE_PIN, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_LOCKSCREEN_SCRAMBLE_PIN, false)
    }
    var lockscreenPinGlassKeys by rememberStoredSetting(SystemUiSettingsKeys.KEY_LOCKSCREEN_PIN_GLASS_KEYS, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_LOCKSCREEN_PIN_GLASS_KEYS, false)
    }
    var lockscreenBouncerFingerprint by rememberStoredSetting(SystemUiSettingsKeys.KEY_LOCKSCREEN_BOUNCER_FINGERPRINT, settingsStore::putInt) {
        settingsStore.getInt(SystemUiSettingsKeys.KEY_LOCKSCREEN_BOUNCER_FINGERPRINT, SystemUiSettingsKeys.BOUNCER_FINGERPRINT_SYSTEM)
    }
    var mediaCardAodMode by rememberStoredSetting(SystemUiSettingsKeys.KEY_MEDIA_CARD_AOD_MODE, settingsStore::putInt) {
        settingsStore.getInt(SystemUiSettingsKeys.KEY_MEDIA_CARD_AOD_MODE, SystemUiSettingsKeys.MEDIA_CARD_AOD_NATIVE)
    }
    var hideLockscreenDate by rememberStoredSetting(SystemUiSettingsKeys.KEY_HIDE_LOCKSCREEN_DATE, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_HIDE_LOCKSCREEN_DATE, false)
    }

    AppScrollPage(
        title = stringResource(R.string.settings_system_ui_section_lockscreen),
        onBack = onBack,
        backContentDescription = stringResource(R.string.settings_system_ui_back),
    ) {
        MissingScopeCard("com.android.systemui", "com.miui.aod", "system")

        AppSection(title = stringResource(R.string.lockscreen_section_aod)) {
            SwitchPreference(
                checked = appSettings.aodFullscreen,
                onCheckedChange = { appSettings.aodFullscreen = it },
                title = stringResource(R.string.tweaks_aod_fullscreen_title),
                summary = stringResource(R.string.tweaks_aod_fullscreen_summary),
            )
            OverlayDropdownPreference(
                title = stringResource(R.string.media_card_aod_title),
                summary = stringResource(R.string.media_card_aod_summary),
                items = listOf(
                    stringResource(R.string.media_card_aod_native),
                    stringResource(R.string.media_card_aod_minute),
                    stringResource(R.string.media_card_aod_realtime),
                ),
                selectedIndex = mediaCardAodMode.coerceIn(
                    SystemUiSettingsKeys.MEDIA_CARD_AOD_NATIVE,
                    SystemUiSettingsKeys.MEDIA_CARD_AOD_REALTIME,
                ),
                onSelectedIndexChange = { mediaCardAodMode = it },
            )
            ArrowPreference(
                title = stringResource(R.string.settings_aod_icons_title),
                summary = stringResource(R.string.settings_aod_icons_summary),
                onClick = onNavigateToAodIcons,
            )
        }

        AppSection(title = stringResource(R.string.lockscreen_section_security)) {
            SwitchPreference(
                checked = appSettings.hideFingerprintLockscreen,
                onCheckedChange = { appSettings.hideFingerprintLockscreen = it },
                title = stringResource(R.string.tweaks_hide_fingerprint_lockscreen_title),
                summary = stringResource(R.string.tweaks_hide_fingerprint_lockscreen_summary),
            )
            SwitchPreference(
                checked = appSettings.hideFingerprintAod,
                onCheckedChange = { appSettings.hideFingerprintAod = it },
                title = stringResource(R.string.tweaks_hide_fingerprint_aod_title),
                summary = stringResource(R.string.tweaks_hide_fingerprint_aod_summary),
            )
            SwitchPreference(
                checked = appSettings.hideFingerprintAppAuth,
                onCheckedChange = { appSettings.hideFingerprintAppAuth = it },
                title = stringResource(R.string.tweaks_hide_fingerprint_app_auth_title),
                summary = stringResource(R.string.tweaks_hide_fingerprint_app_auth_summary),
            )
            if (PlatformLevel.isOs4) {
                OverlayDropdownPreference(
                    title = stringResource(R.string.settings_lockscreen_bouncer_fingerprint_title),
                    summary = stringResource(R.string.settings_lockscreen_bouncer_fingerprint_summary),
                    items = listOf(
                        stringResource(R.string.settings_lockscreen_bouncer_fingerprint_system),
                        stringResource(R.string.settings_lockscreen_bouncer_fingerprint_off),
                        stringResource(R.string.settings_lockscreen_bouncer_fingerprint_first),
                    ),
                    selectedIndex = lockscreenBouncerFingerprint.coerceIn(
                        SystemUiSettingsKeys.BOUNCER_FINGERPRINT_SYSTEM,
                        SystemUiSettingsKeys.BOUNCER_FINGERPRINT_FIRST,
                    ),
                    onSelectedIndexChange = { lockscreenBouncerFingerprint = it },
                )
                SwitchPreference(
                    checked = lockscreenScramblePin,
                    onCheckedChange = { lockscreenScramblePin = it },
                    title = stringResource(R.string.settings_lockscreen_scramble_pin_title),
                    summary = stringResource(R.string.settings_lockscreen_scramble_pin_summary),
                )
                SwitchPreference(
                    checked = lockscreenPinGlassKeys,
                    onCheckedChange = { lockscreenPinGlassKeys = it },
                    title = stringResource(R.string.settings_lockscreen_pin_glass_keys_title),
                    summary = stringResource(R.string.settings_lockscreen_pin_glass_keys_summary),
                )
            }
        }

        AppSection(title = stringResource(R.string.lockscreen_section_appearance)) {
            SwitchPreference(
                checked = appSettings.hideLockscreenStatusBar,
                onCheckedChange = { appSettings.hideLockscreenStatusBar = it },
                title = stringResource(R.string.tweaks_hide_lockscreen_status_bar_title),
                summary = stringResource(R.string.tweaks_hide_lockscreen_status_bar_summary),
            )
            SwitchPreference(
                checked = hideLockscreenDate,
                onCheckedChange = { hideLockscreenDate = it },
                title = stringResource(R.string.tweaks_hide_lockscreen_date_title),
                summary = stringResource(R.string.tweaks_hide_lockscreen_date_summary),
            )
            if (PlatformLevel.isOs4) {
                ArrowPreference(
                    title = stringResource(R.string.settings_charging_detail_options),
                    summary = stringResource(R.string.settings_charging_detail_options_summary),
                    onClick = onNavigateToChargingDetail,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_lockscreen_bottom_text_options),
                    summary = stringResource(R.string.settings_lockscreen_bottom_text_options_summary),
                    onClick = onNavigateToLockscreenBottomText,
                )
            }
        }

        if (PlatformLevel.isOs4) {
            AppSection(title = stringResource(R.string.lockscreen_section_notifications)) {
                OverlayDropdownPreference(
                    title = stringResource(R.string.settings_lockscreen_fingerprint_avoid),
                    summary = stringResource(R.string.settings_lockscreen_fingerprint_avoid_summary),
                    items = listOf(
                        stringResource(R.string.settings_fingerprint_avoid_default),
                        stringResource(R.string.settings_fingerprint_avoid_none),
                        stringResource(R.string.settings_fingerprint_avoid_always),
                    ),
                    selectedIndex = appSettings.lockscreenFingerprintAvoid.coerceIn(0, 2),
                    onSelectedIndexChange = { appSettings.lockscreenFingerprintAvoid = it },
                )
                SwitchPreference(
                    checked = appSettings.lockscreenAllNotifications,
                    onCheckedChange = { appSettings.lockscreenAllNotifications = it },
                    title = stringResource(R.string.settings_lockscreen_all_notifications_title),
                    summary = stringResource(R.string.settings_lockscreen_all_notifications_summary),
                )
                SwitchPreference(
                    checked = appSettings.lockscreenKeepNotifications,
                    onCheckedChange = { appSettings.lockscreenKeepNotifications = it },
                    title = stringResource(R.string.settings_lockscreen_keep_notifications_title),
                    summary = stringResource(R.string.settings_lockscreen_keep_notifications_summary),
                )
            }
        }
    }
}

/** Control Center second-level page (System UI → Control Center). */
@Composable
fun SystemUiControlCenterPage(
    onBack: () -> Unit,
    onNavigateToSliderPercentage: () -> Unit,
) {
    val appSettings = LocalAppSettings.current
    val settingsStore = LocalAppSettingsStore.current
    var deviceCenterSingleRow by rememberStoredSetting(SystemUiSettingsKeys.KEY_CC_DEVICE_CENTER_SINGLE_ROW, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_CC_DEVICE_CENTER_SINGLE_ROW, false)
    }
    var hideCcEditButton by rememberStoredSetting(SystemUiSettingsKeys.KEY_CC_HIDE_EDIT_BUTTON, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_CC_HIDE_EDIT_BUTTON, false)
    }
    var hideCcSecurityFooter by rememberStoredSetting(SystemUiSettingsKeys.KEY_CC_HIDE_SECURITY_FOOTER, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_CC_HIDE_SECURITY_FOOTER, false)
    }
    var ccCellularFiveG by rememberStoredSetting(SystemUiSettingsKeys.KEY_CC_CELLULAR_FIVEG_TOGGLE, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_CC_CELLULAR_FIVEG_TOGGLE, false)
    }
    var ccFiveGTile by rememberStoredSetting(SystemUiSettingsKeys.KEY_CC_FIVEG_TILE, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_CC_FIVEG_TILE, false)
    }
    var unlockClassicStyle by rememberStoredSetting(SystemUiSettingsKeys.KEY_CONTROL_CENTER_UNLOCK_CLASSIC_STYLE, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_CONTROL_CENTER_UNLOCK_CLASSIC_STYLE, false)
    }
    var ccExtraDimIconFix by rememberStoredSetting(SystemUiSettingsKeys.KEY_CC_EXTRA_DIM_ICON_FIX, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_CC_EXTRA_DIM_ICON_FIX, false)
    }
    var tileMessageDialog by rememberSaveable { mutableStateOf(false) }
    var tileMessageSeconds by rememberSaveable {
        mutableFloatStateOf(
            TileStateMessageDuration.normalize(
                settingsStore.getInt(SystemUiSettingsKeys.KEY_CC_TILE_MESSAGE_DURATION_MS, TileStateMessageDuration.DEFAULT_MS),
            ) / 1000f,
        )
    }
    val tileMessageSlider = rememberSliderEdit(tileMessageSeconds)
    fun setTileMessageSeconds(value: Float) {
        val milliseconds = TileStateMessageDuration.normalize((value * 1000).roundToInt())
        tileMessageSeconds = milliseconds / 1000f
        settingsStore.putInt(SystemUiSettingsKeys.KEY_CC_TILE_MESSAGE_DURATION_MS, milliseconds)
    }

    AppScrollPage(
        title = stringResource(R.string.tweaks_control_center_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.settings_system_ui_back),
    ) {
        MissingScopeCard("com.android.systemui")

        AppSection(title = stringResource(R.string.tweaks_control_center_title)) {
            ArrowPreference(
                title = stringResource(R.string.cc_tile_message_duration_title),
                summary = stringResource(R.string.cc_tile_message_duration_summary),
                onClick = { tileMessageDialog = true },
                holdDownState = tileMessageDialog,
                endActions = {
                    Text(
                        stringResource(
                            R.string.cc_tile_message_duration_value,
                            java.text.DecimalFormat("0.0").format(tileMessageSlider.value),
                        ),
                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    )
                },
                bottomAction = {
                    Slider(
                        value = tileMessageSlider.value,
                        onValueChange = {
                            tileMessageSlider.update(TileStateMessageDuration.normalize((it * 1000).roundToInt()) / 1000f)
                        },
                        onValueChangeFinished = { tileMessageSlider.finish()?.let(::setTileMessageSeconds) },
                        valueRange = 0f..5f,
                        steps = 49,
                        showKeyPoints = true,
                        keyPoints = TileStateMessageDuration.SNAP_SECONDS,
                        hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                    )
                },
            )
            ArrowPreference(
                title = stringResource(R.string.tweaks_slider_show_percentage_title),
                summary = stringResource(sliderDisplayModeLabels[appSettings.sliderDisplayMode.coerceIn(sliderDisplayModeLabels.indices)]),
                onClick = onNavigateToSliderPercentage,
            )
            if (PlatformLevel.isOs4) {
                SwitchPreference(
                    checked = deviceCenterSingleRow,
                    onCheckedChange = { deviceCenterSingleRow = it },
                    title = stringResource(R.string.cc_device_center_single_row_title),
                    summary = stringResource(R.string.cc_device_center_single_row_summary),
                )
                SwitchPreference(
                    checked = hideCcEditButton,
                    onCheckedChange = { hideCcEditButton = it },
                    title = stringResource(R.string.cc_hide_edit_button_title),
                    summary = stringResource(R.string.cc_hide_edit_button_summary),
                )
                SwitchPreference(
                    checked = hideCcSecurityFooter,
                    onCheckedChange = { hideCcSecurityFooter = it },
                    title = stringResource(R.string.cc_hide_security_footer_title),
                    summary = stringResource(R.string.cc_hide_security_footer_summary),
                )
                SwitchPreference(
                    checked = ccCellularFiveG,
                    onCheckedChange = { ccCellularFiveG = it },
                    title = stringResource(R.string.cc_cellular_5g_toggle_title),
                    summary = stringResource(R.string.cc_cellular_5g_toggle_summary),
                )
                SwitchPreference(
                    checked = ccFiveGTile,
                    onCheckedChange = { ccFiveGTile = it },
                    title = stringResource(R.string.cc_5g_tile_title),
                    summary = stringResource(R.string.cc_5g_tile_summary),
                )
                SwitchPreference(
                    checked = unlockClassicStyle,
                    onCheckedChange = { unlockClassicStyle = it },
                    title = stringResource(R.string.cc_unlock_classic_style_title),
                    summary = stringResource(R.string.cc_unlock_classic_style_summary),
                )
                SwitchPreference(
                    checked = ccExtraDimIconFix,
                    onCheckedChange = { ccExtraDimIconFix = it },
                    title = stringResource(R.string.cc_extra_dim_icon_fix_title),
                    summary = stringResource(R.string.cc_extra_dim_icon_fix_summary),
                )
            }
        }

        TileStateMessageDurationDialog(
            show = tileMessageDialog,
            current = tileMessageSeconds,
            onConfirm = ::setTileMessageSeconds,
            onDismiss = { tileMessageDialog = false },
        )
    }
}

/** Volume panel second-level page (System UI → Volume panel). */
@Composable
fun SystemUiVolumePanelPage(onBack: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    var appVolume by rememberStoredSetting(SystemUiSettingsKeys.KEY_VOLUME_APP_VOLUME, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_VOLUME_APP_VOLUME, false)
    }
    var appVolumePercent by rememberStoredSetting(SystemUiSettingsKeys.KEY_VOLUME_APP_VOLUME_PERCENT, settingsStore::putInt) {
        settingsStore.getInt(SystemUiSettingsKeys.KEY_VOLUME_APP_VOLUME_PERCENT, SystemUiSettingsKeys.APP_VOLUME_PERCENT_INSIDE).coerceIn(0, 2)
    }
    val percentColorKey = SystemUiSettingsKeys.KEY_VOLUME_APP_VOLUME_PERCENT_COLOR
    var appVolumePercentColor by rememberStoredSetting(percentColorKey, settingsStore::putInt) {
        settingsStore.getInt(percentColorKey, 0)
    }
    var appVolumeAutoExpand by rememberStoredSetting(SystemUiSettingsKeys.KEY_VOLUME_APP_VOLUME_AUTO_EXPAND, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_VOLUME_APP_VOLUME_AUTO_EXPAND, false)
    }
    var headsetAnc by rememberStoredSetting(SystemUiSettingsKeys.KEY_VOLUME_HEADSET_ANC, settingsStore::putBoolean) {
        settingsStore.getBoolean(SystemUiSettingsKeys.KEY_VOLUME_HEADSET_ANC, false)
    }
    val aospVolumePanel = remember { settingsStore.getBoolean(PlatformSettingsKeys.KEY_AOSP_VOLUME_PANEL, false) }

    AppScrollPage(
        title = stringResource(R.string.volume_panel_section),
        onBack = onBack,
        backContentDescription = stringResource(R.string.settings_system_ui_back),
    ) {
        MissingScopeCard("com.android.systemui")

        if (PlatformLevel.isOs4) {
            AppSection(title = stringResource(R.string.volume_panel_section)) {
                SwitchPreference(
                    checked = appVolume && !aospVolumePanel,
                    onCheckedChange = { appVolume = it },
                    title = stringResource(R.string.app_volume_title),
                    summary = stringResource(if (aospVolumePanel) R.string.app_volume_summary_aosp else R.string.app_volume_summary),
                    enabled = !aospVolumePanel,
                )
                SwitchPreference(
                    checked = appVolumeAutoExpand,
                    onCheckedChange = { appVolumeAutoExpand = it },
                    title = stringResource(R.string.app_volume_auto_expand_title),
                    summary = stringResource(R.string.app_volume_auto_expand_summary),
                    enabled = appVolume && !aospVolumePanel,
                )
                OverlayDropdownPreference(
                    title = stringResource(R.string.app_volume_percent_title),
                    summary = stringResource(R.string.app_volume_percent_summary),
                    items = listOf(
                        stringResource(R.string.app_volume_percent_inside),
                        stringResource(R.string.app_volume_percent_outside),
                        stringResource(R.string.app_volume_percent_hidden),
                    ),
                    selectedIndex = appVolumePercent.coerceIn(0, 2),
                    onSelectedIndexChange = { appVolumePercent = it },
                    enabled = appVolume && !aospVolumePanel,
                )
                OverlayDropdownPreference(
                    title = stringResource(R.string.app_volume_percent_color_title),
                    summary = stringResource(R.string.app_volume_percent_color_summary),
                    items = AppVolumePercentColor.entries.map { mode ->
                        stringResource(
                            when (mode) {
                                AppVolumePercentColor.INHERITED -> R.string.app_volume_percent_color_inherited
                                AppVolumePercentColor.APP_ICON -> R.string.app_volume_percent_color_icon
                                AppVolumePercentColor.BLUE -> R.string.theme_accent_blue
                                AppVolumePercentColor.GREEN -> R.string.theme_accent_green
                                AppVolumePercentColor.ORANGE -> R.string.theme_accent_orange
                                AppVolumePercentColor.RED -> R.string.theme_accent_red
                                AppVolumePercentColor.PURPLE -> R.string.theme_accent_purple
                                AppVolumePercentColor.NEUTRAL -> R.string.app_volume_percent_color_off
                            },
                        )
                    },
                    selectedIndex = AppVolumePercentColor.fromStored(appVolumePercentColor).ordinal,
                    onSelectedIndexChange = { appVolumePercentColor = it },
                    enabled = appVolume && !aospVolumePanel && appVolumePercent != SystemUiSettingsKeys.APP_VOLUME_PERCENT_HIDDEN,
                )
                SwitchPreference(
                    checked = headsetAnc && !aospVolumePanel,
                    onCheckedChange = { headsetAnc = it },
                    title = stringResource(R.string.headset_anc_title),
                    summary = stringResource(if (aospVolumePanel) R.string.headset_anc_summary_aosp else R.string.headset_anc_summary),
                    enabled = !aospVolumePanel,
                )
            }
        }
    }
}

/** Navigation bar & gesture-pill second-level page (System UI → Navigation Bar). */
@Composable
fun SystemUiNavigationBarPage(onBack: () -> Unit) {
    val appSettings = LocalAppSettings.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val upstreamBackGesture = com.takekazex.hypertweak.ui.effect.rememberUpstreamBackGestureInstalled()
    val settingsStore = LocalAppSettingsStore.current
    var bottomCorners by rememberStoredSetting(PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS, settingsStore::putInt) {
        settingsStore.getInt(PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS, 0)
    }
    var bottomCornerLeftSpec by rememberStoredSetting(PlatformSettingsKeys.KEY_BOTTOM_CORNER_LEFT_ACTION, settingsStore::putString) {
        settingsStore.getString(PlatformSettingsKeys.KEY_BOTTOM_CORNER_LEFT_ACTION, "")
    }
    var bottomCornerRightSpec by rememberStoredSetting(PlatformSettingsKeys.KEY_BOTTOM_CORNER_RIGHT_ACTION, settingsStore::putString) {
        settingsStore.getString(PlatformSettingsKeys.KEY_BOTTOM_CORNER_RIGHT_ACTION, "")
    }
    val installedAssistants by produceState(initialValue = emptyList<Pair<String, String>>(), context) {
        value = withContext(Dispatchers.IO) { queryInstalledAssistants(context) }
    }
    val powerButtonActionOptions = remember {
        listOf(
            PlatformSettingsKeys.POWER_BUTTON_ACTION_DISABLED to resources.getString(R.string.tweaks_power_button_action_follow_system),
            PlatformSettingsKeys.POWER_BUTTON_ACTION_CIRCLE_TO_SEARCH to resources.getString(R.string.tweaks_action_circle_to_search),
            PlatformSettingsKeys.POWER_BUTTON_ACTION_GOOGLE_LENS to resources.getString(R.string.tweaks_action_google_lens),
            PlatformSettingsKeys.POWER_BUTTON_ACTION_DEFAULT_ASSISTANT to resources.getString(R.string.tweaks_action_default_assistant),
        )
    }

    AppScrollPage(
        title = stringResource(R.string.tweaks_navigation_bar_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.settings_system_ui_back),
    ) {
        MissingScopeCard("com.android.systemui", "system", "com.android.settings")

        AppSection(title = stringResource(R.string.navbar_section_gesture_pill)) {
            SwitchPreference(
                checked = appSettings.hideGestureBar,
                onCheckedChange = { appSettings.hideGestureBar = it },
                title = stringResource(R.string.tweaks_hide_gesture_bar_title),
                summary = stringResource(R.string.tweaks_hide_gesture_bar_summary),
            )
            SwitchPreference(
                checked = appSettings.gestureBarRaiseLayout && appSettings.hideGestureBar,
                onCheckedChange = { appSettings.gestureBarRaiseLayout = it },
                title = stringResource(R.string.tweaks_raise_layout_title),
                summary = stringResource(R.string.tweaks_raise_layout_summary),
                enabled = appSettings.hideGestureBar,
            )
            SwitchPreference(
                checked = appSettings.gestureBarAttachTransition,
                onCheckedChange = { appSettings.gestureBarAttachTransition = it },
                title = stringResource(R.string.tweaks_gesture_bar_attach_transition_title),
                summary = stringResource(R.string.tweaks_gesture_bar_attach_transition_summary),
                enabled = !appSettings.hideGestureBar,
            )
            SwitchPreference(
                checked = appSettings.hideGestureBarRecents,
                onCheckedChange = { appSettings.hideGestureBarRecents = it },
                title = stringResource(R.string.tweaks_hide_gesture_bar_recents_title),
                summary = stringResource(R.string.tweaks_hide_gesture_bar_recents_summary),
                enabled = !appSettings.hideGestureBar,
            )
            SwitchPreference(
                checked = appSettings.hideGestureBarLauncher,
                onCheckedChange = { appSettings.hideGestureBarLauncher = it },
                title = stringResource(R.string.tweaks_hide_gesture_bar_launcher_title),
                summary = stringResource(R.string.tweaks_hide_gesture_bar_launcher_summary),
                enabled = !appSettings.hideGestureBar,
            )
            SwitchPreference(
                checked = appSettings.gestureBarAutoHide,
                onCheckedChange = { appSettings.gestureBarAutoHide = it },
                title = stringResource(R.string.tweaks_gesture_bar_auto_hide_title),
                summary = stringResource(R.string.tweaks_gesture_bar_auto_hide_summary),
                enabled = !appSettings.hideGestureBar,
            )
        }

        AppSection(title = stringResource(R.string.navbar_section_shortcuts)) {
            SwitchPreference(
                checked = appSettings.contextualSearchLongPress,
                onCheckedChange = { appSettings.contextualSearchLongPress = it },
                title = stringResource(R.string.tweaks_cts_long_press_title),
                summary = stringResource(
                    if (upstreamBackGesture == true) R.string.back_gesture_upstream_summary
                    else R.string.tweaks_cts_long_press_summary,
                ),
                enabled = upstreamBackGesture == false,
            )
            OverlayDropdownPreference(
                title = stringResource(R.string.tweaks_power_button_action_title),
                summary = stringResource(R.string.tweaks_power_button_action_summary),
                items = powerButtonActionOptions.map { it.second },
                selectedIndex = powerButtonActionOptions.indexOfFirst {
                    it.first == appSettings.powerButtonAction
                }.coerceAtLeast(0),
                onSelectedIndexChange = { index ->
                    powerButtonActionOptions.getOrNull(index)?.first?.let {
                        appSettings.powerButtonAction = it
                    }
                },
            )
        }
        if (PlatformLevel.isOs4) {
            AppSection(title = stringResource(R.string.navbar_section_bottom_corners)) {
                MissingScopeCard("com.miui.home", "com.android.systemui", "system")
                val leftResolved = BottomCornerActions.resolve(bottomCorners, bottomCornerLeftSpec, bottomCornerRightSpec, false)
                val rightResolved = BottomCornerActions.resolve(bottomCorners, bottomCornerLeftSpec, bottomCornerRightSpec, true)
                val assistantFormat = stringResource(R.string.bottom_corner_action_assistant_format)
                val baseOptions = listOf<Pair<BottomCornerAction, String>>(
                    BottomCornerAction.FollowSystem to stringResource(R.string.tweaks_power_button_action_follow_system),
                    BottomCornerAction.Off to stringResource(R.string.bottom_corner_action_off),
                    BottomCornerAction.DefaultAssistant to stringResource(R.string.tweaks_action_default_assistant),
                    BottomCornerAction.GoogleLens to stringResource(R.string.tweaks_action_google_lens),
                    BottomCornerAction.CircleToSearch to stringResource(R.string.tweaks_action_circle_to_search),
                    BottomCornerAction.Flashlight to stringResource(R.string.bottom_corner_action_flashlight),
                    BottomCornerAction.ForceStop to stringResource(R.string.bottom_corner_action_force_stop),
                    BottomCornerAction.Screenshot to stringResource(R.string.bottom_corner_action_screenshot),
                    BottomCornerAction.PreviousApp to stringResource(R.string.bottom_corner_action_previous_app),
                    BottomCornerAction.LockScreen to stringResource(R.string.bottom_corner_action_lock_screen),
                    BottomCornerAction.ExpandNotifications to stringResource(R.string.bottom_corner_action_expand_notifications),
                    BottomCornerAction.ExpandControlCenter to stringResource(R.string.bottom_corner_action_expand_control_center),
                )
                val assistantOptions = installedAssistants.map { (pkg, label) ->
                    BottomCornerAction.Assistant(pkg) to String.format(assistantFormat, label)
                }
                val optionEntries = buildList {
                    addAll(baseOptions)
                    addAll(assistantOptions)
                    val knownPackages = installedAssistants.mapTo(HashSet()) { it.first }
                    for (resolved in listOf(leftResolved, rightResolved)) {
                        if (resolved is BottomCornerAction.Assistant && knownPackages.add(resolved.packageName)) {
                            add(resolved to String.format(assistantFormat, resolved.packageName))
                        }
                    }
                }
                val optionLabels = optionEntries.map { it.second }
                OverlayDropdownPreference(
                    title = stringResource(R.string.bottom_corner_left_title),
                    items = optionLabels,
                    selectedIndex = optionEntries.indexOfFirst { it.first == leftResolved }.coerceAtLeast(0),
                    onSelectedIndexChange = { index ->
                        val chosen = optionEntries.getOrNull(index)?.first ?: return@OverlayDropdownPreference
                        bottomCornerLeftSpec = chosen.spec
                        bottomCorners = BottomCornerActions.withAction(bottomCorners, false, chosen.nativeSlot)
                    },
                )
                OverlayDropdownPreference(
                    title = stringResource(R.string.bottom_corner_right_title),
                    items = optionLabels,
                    selectedIndex = optionEntries.indexOfFirst { it.first == rightResolved }.coerceAtLeast(0),
                    onSelectedIndexChange = { index ->
                        val chosen = optionEntries.getOrNull(index)?.first ?: return@OverlayDropdownPreference
                        bottomCornerRightSpec = chosen.spec
                        bottomCorners = BottomCornerActions.withAction(bottomCorners, true, chosen.nativeSlot)
                    },
                )
            }
        }
    }
}

private val sliderDisplayModeLabels = listOf(
    R.string.slider_percentage_off, R.string.slider_percentage_cc_only,
    R.string.slider_percentage_popup_only, R.string.slider_percentage_both,
)

private fun queryInstalledAssistants(context: Context): List<Pair<String, String>> {
    val pm = context.packageManager
    val packages = LinkedHashSet<String>()
    runCatching {
        pm.queryIntentServices(
            Intent("android.service.voice.VoiceInteractionService"),
            PackageManager.GET_META_DATA,
        )
    }.getOrDefault(emptyList()).forEach { info ->
        info.serviceInfo?.packageName?.takeIf { it.isNotEmpty() }?.let { packages += it }
    }
    runCatching {
        pm.queryIntentActivities(
            Intent(Intent.ACTION_ASSIST),
            PackageManager.MATCH_DEFAULT_ONLY,
        )
    }.getOrDefault(emptyList()).forEach { info ->
        info.activityInfo?.packageName?.takeIf { it.isNotEmpty() }?.let { packages += it }
    }
    return packages.mapNotNull { pkg ->
        runCatching {
            val appInfo = pm.getApplicationInfo(pkg, 0)
            val label = pm.getApplicationLabel(appInfo).toString().trim().ifEmpty { pkg }
            pkg to label
        }.getOrNull()
    }.sortedBy { it.second.lowercase() }
}
