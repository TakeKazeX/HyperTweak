package com.takekazex.hypertweak.app.functions

import android.content.Context
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.AodSettingsKeys as Aod
import com.takekazex.hypertweak.settings.contract.BackGestureKeys as Back
import com.takekazex.hypertweak.settings.contract.LauncherDesktopKeys as Desktop
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys as Platform
import com.takekazex.hypertweak.settings.contract.ScreenshotSettingsKeys as Screenshot
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys as Ui
import com.takekazex.hypertweak.ui.theme.PaletteStyleOption

internal typealias Label = (Context) -> String

/** One selectable value: the token callers use, what is stored, and the text the settings page shows. */
internal class ValueOption(val token: String, val stored: Any, val label: Label)

internal fun text(id: Int, vararg args: Any): Label = { it.getString(id, *args) }

private val slotModes = listOf(R.string.icon_slot_mode_follow, R.string.icon_slot_mode_visible,
    R.string.icon_slot_mode_status_bar, R.string.icon_slot_mode_control_center, R.string.icon_slot_mode_hidden)
private val airplaneLabels = listOf(R.string.icon_airplane_label_system, R.string.icon_airplane_label_hide,
    R.string.icon_airplane_label_icon, R.string.icon_airplane_label_icon_start, R.string.icon_airplane_label_icon_end)
private val simVisibility = listOf(R.string.icon_sim_visibility_default, R.string.icon_sim_visibility_status_bar,
    R.string.icon_sim_visibility_all)
private val headerAlignment = listOf(R.string.notification_header_alignment_start,
    R.string.notification_header_alignment_center, R.string.notification_header_alignment_end)
private val weatherItems = listOf(R.string.notification_header_weather_condition,
    R.string.notification_header_weather_temperature, R.string.notification_header_weather_rain,
    R.string.notification_header_weather_region_option)

internal fun slotLabel(mode: Int) = slotModes[mode]

/**
 * Labels of dropdowns whose stored value is the option's position, in stored order. The binding
 * generator already finds plain dropdowns; this covers rows with mapped or shared option lists.
 * [FunctionCatalogTest] fails when a small integer choice has no labels.
 */
internal val indexedLabels: Map<String, List<Int>> = mapOf(
    "app_ui_style" to listOf(R.string.appearance_ui_style_os3, R.string.appearance_ui_style_os4),
    "theme_palette_style" to PaletteStyleOption.entries.sortedBy { it.persistedId }.map { it.labelRes },
    Desktop.KEY_ICON_THEME_MODE to listOf(R.string.desktop_icon_theme_stock, R.string.desktop_icon_theme_unlock,
        R.string.desktop_icon_theme_mono, R.string.desktop_icon_theme_monet, R.string.desktop_icon_theme_custom),
    "aosp_ime_raise_style" to listOf(R.string.ime_raise_style_aosp, R.string.ime_raise_style_miui),
    Platform.KEY_VOLUME_KEY_STEP_SCOPE to listOf(R.string.volume_key_scope_media, R.string.volume_key_scope_active_stream),
    Screenshot.KEY_SCREENSHOT_FRAME_EDITOR_MODE to listOf(R.string.screenshot_frame_editor_removable,
        R.string.screenshot_frame_editor_crop),
    Platform.KEY_SECURITY_CENTER_BATTERY_HEALTH_ALGORITHM to listOf(R.string.security_center_battery_health_official,
        R.string.security_center_battery_health_raw_soh, R.string.security_center_battery_health_charge_full,
        R.string.security_center_battery_health_fcc),
    "systemui_volume_app_volume_percent_color" to listOf(R.string.app_volume_percent_color_inherited,
        R.string.app_volume_percent_color_icon, R.string.theme_accent_blue, R.string.theme_accent_green,
        R.string.theme_accent_orange, R.string.theme_accent_red, R.string.theme_accent_purple,
        R.string.app_volume_percent_color_off),
    // Stored 0 is the per-icon mode although the page lists it last.
    "systemui_cc_icon_row_mode" to listOf(R.string.icon_cc_row_custom, R.string.icon_cc_row_first, R.string.icon_cc_row_second),
    "icon_privacy_indicator_mode" to listOf(R.string.privacy_indicator_mode_default,
        R.string.privacy_indicator_mode_cc_only, R.string.privacy_indicator_mode_sb_only),
    "icon_tuner_position" to listOf(R.string.icon_position_system, R.string.icon_position_wifi_before_mobile,
        R.string.icon_position_custom, R.string.icon_position_mobile_before_wifi),
    "icon_tuner_mobile_row_style" to listOf(R.string.icon_mobile_row_style_slot, R.string.icon_mobile_row_style_data),
    "icon_stacked_signal_style" to listOf(R.string.icon_stacked_signal_artwork_hyperos3,
        R.string.icon_stacked_signal_artwork_ios27, R.string.icon_stacked_signal_artwork_capsule),
    "icon_cellular_roam_mode" to listOf(R.string.icon_native_roaming_system, R.string.icon_native_roaming_hide_regular,
        R.string.icon_native_roaming_hide_small, R.string.icon_native_roaming_hide_both),
    "icon_tuner_wifi_standard_mode" to listOf(R.string.icon_wifi_standard_follow, R.string.icon_wifi_standard_hide,
        R.string.icon_wifi_standard_native, R.string.icon_wifi_standard_custom),
    "icon_stacked_type_label_style" to listOf(R.string.icon_stacked_type_label_style_standalone,
        R.string.icon_stacked_type_label_style_per_row),
    "icon_tuner_cellular_type_order" to listOf(R.string.icon_type_order_default, R.string.icon_type_order_swap,
        R.string.icon_type_order_right, R.string.icon_type_order_left),
    "icon_cc_carrier_name_hiding" to listOf(R.string.icon_cc_carrier_name_show, R.string.icon_cc_carrier_name_hide_one,
        R.string.icon_cc_carrier_name_hide_two, R.string.icon_cc_carrier_name_hide_both),
    "icon_duo_expanded" to listOf(R.string.icon_duo_keep, R.string.icon_duo_native),
    "icon_duo_expanded_signal_style" to listOf(R.string.icon_signal_style_normal, R.string.icon_signal_style_stacked),
    "icon_airplane_label_control_center" to airplaneLabels,
    "icon_airplane_label_notification" to airplaneLabels,
    "icon_airplane_label_keyguard" to airplaneLabels,
    "icon_net_speed_layout" to listOf(R.string.icon_net_speed_layout_system, R.string.icon_net_speed_layout_single_row,
        R.string.icon_net_speed_layout_dual_row),
    "icon_net_speed_content" to listOf(R.string.icon_net_speed_content_total, R.string.icon_net_speed_content_download,
        R.string.icon_net_speed_content_upload),
    "icon_net_speed_arrow" to listOf(R.string.icon_net_speed_arrow_line, R.string.icon_net_speed_arrow_triangle,
        R.string.icon_net_speed_arrow_idle_outline, R.string.icon_net_speed_arrow_chevron, R.string.icon_net_speed_arrow_none),
    "icon_net_speed_precision" to listOf(R.string.icon_net_speed_precision_system,
        R.string.icon_net_speed_precision_one_decimal, R.string.icon_net_speed_precision_integer),
    "icon_net_speed_unit" to listOf(R.string.icon_net_speed_unit_bytes_per_second, R.string.icon_net_speed_unit_bytes,
        R.string.icon_net_speed_unit_prefix, R.string.icon_net_speed_unit_prefix_per_second),
    "icon_net_speed_interval" to listOf(R.string.icon_net_speed_interval_system, R.string.icon_net_speed_interval_1s,
        R.string.icon_net_speed_interval_2s, R.string.icon_net_speed_interval_3s),
    "icon_panel_transition" to listOf(R.string.icon_panel_transition_follow, R.string.icon_panel_transition_fade),
    "icon_left_container_mode" to listOf(R.string.icon_left_mode_disabled, R.string.icon_left_mode_home, R.string.icon_left_mode_both),
    "icon_left_keyguard_carrier" to listOf(R.string.icon_left_keyguard_carrier_replace, R.string.icon_left_keyguard_carrier_intro),
    "systemui_cc_battery_percent_style" to listOf(R.string.icon_battery_style_system,
        R.string.icon_battery_style_trailing, R.string.icon_battery_style_leading),
    "icon_sim_one_visibility" to simVisibility,
    "icon_sim_two_visibility" to simVisibility,
    "icon_non_default_sim_visibility" to simVisibility,
    "lockscreen_bottom_text_mode" to listOf(R.string.bottom_text_mode_blacklist, R.string.bottom_text_mode_whitelist),
    "notification_header_date_alignment" to headerAlignment,
    "notification_header_time_alignment" to headerAlignment,
    "notification_header_weather_type" to weatherItems,
    Platform.KEY_WIFI_SAVED_NETWORKS_ENTRY_POSITION to listOf(R.string.wifi_saved_networks_position_default,
        R.string.wifi_saved_networks_position_accel, R.string.wifi_saved_networks_position_advanced),
    Platform.KEY_SHOW_IN_SETTINGS_POSITION to listOf(R.string.settings_entry_position_top,
        R.string.settings_entry_position_bottom),
)

/** Booleans the page shows as two named choices, as (label for false, label for true). */
internal val booleanLabels: Map<String, Pair<Int, Int>> = mapOf(
    "icon_duo_cellular_dots" to (R.string.icon_duo_cellular_bars to R.string.icon_duo_cellular_dots),
    "icon_duo_dual_dots" to (R.string.icon_duo_dual_dots_data to R.string.icon_duo_dual_dots_both),
    "fullscreen_direct_back" to (R.string.fullscreen_back_show_bars to R.string.fullscreen_back_direct),
    "systemui_control_center_slider_same_percentage_style_enabled" to
        (R.string.slider_percentage_normal to R.string.slider_percentage_unified),
)

internal val secondWeatherLabels = listOf(R.string.notification_header_weather_none) + weatherItems

/** [parent] must hold one of [values] (public tokens) before the dependent setting shows any effect. */
internal class Requirement(val parent: String, vararg val values: String)

/** Mirrors the `enabled` and expandable-content conditions of the settings pages. */
internal fun requirements(key: String): List<Requirement> = when {
    key.startsWith("systemui_control_center_corner_") && key.endsWith("_dp") ->
        listOf(Requirement(Ui.KEY_CC_CORNER_ENABLED, "true"))
    key.startsWith("systemui_control_center_size_") || key == Ui.KEY_CC_CARD_SIZES ->
        listOf(Requirement(Ui.KEY_CC_RESIZE_ENABLED, "true"))
    key.startsWith("glass_tuner_") && key != "glass_tuner_enabled" -> listOf(Requirement("glass_tuner_enabled", "true"))
    key == Platform.KEY_VOLUME_KEY_STEP_SCOPE || key == Platform.KEY_VOLUME_KEY_STEP_COUNT ->
        listOf(Requirement(Platform.KEY_VOLUME_KEY_STEP_ENABLED, "true"))
    key == Platform.KEY_BATTERY_AUTO_POWER_SAVE_THRESHOLD ->
        listOf(Requirement(Platform.KEY_BATTERY_AUTO_POWER_SAVE_ENABLED, "true"))
    key == "icon_duo_expanded_signal_style" || key.startsWith("icon_duo_") -> listOf(Requirement("icon_signal_style", "duo"))
    key == "icon_stacked_signal_style" || key == "icon_tuner_stacked_weight" ->
        listOf(Requirement("icon_signal_style", "stacked", "duo"))
    key == "icon_stacked_type_label_style" -> listOf(Requirement("icon_signal_style", "stacked"),
        Requirement("icon_stacked_signal_style", "2"))
    key.startsWith("icon_tuner_wifi_padding_") -> listOf(Requirement("icon_tuner_wifi_padding", "true"))
    key == "icon_tuner_type_weight" || key == "icon_tuner_type_size_percent" ->
        listOf(Requirement("icon_tuner_type_typography", "true"))
    key == "statusbar_notif_icon_max" -> listOf(Requirement("statusbar_notif_max", "true"))
    key == "icon_net_speed_arrow" || key == "icon_net_speed_text_size_percent" || key == "icon_net_speed_weight" ->
        listOf(Requirement("icon_net_speed_layout", "1", "2"))
    key == "icon_net_speed_row_spacing_percent" -> listOf(Requirement("icon_net_speed_layout", "2"))
    key == "icon_net_speed_content" -> listOf(Requirement("icon_net_speed_layout", "0", "1"))
    key == "icon_net_speed_slow_threshold_kb" -> listOf(Requirement("icon_net_speed_hide_slow", "true"))
    key == "icon_left_keyguard_carrier" -> listOf(Requirement("icon_left_container_mode", "2"))
    key.startsWith("icon_left_") && key != "icon_left_container_mode" ->
        listOf(Requirement("icon_left_container_mode", "1", "2"))
    key == "icon_airplane_label_notification" -> listOf(Requirement("notification_header_hide_carrier", "false"))
    key == "systemui_cc_carrier_two_line" -> listOf(Requirement("systemui_cc_hide_date", "true"))
    key == "systemui_cc_carrier_show_badge" || key == "systemui_cc_carrier_show_non_data_type" ->
        listOf(Requirement("systemui_cc_hide_date", "true"), Requirement("systemui_cc_carrier_two_line", "true"))
    key.startsWith("lockscreen_charging_detail_") -> listOf(Requirement("lockscreen_charging_detail", "true"))
    key.startsWith("lockscreen_bottom_text_") -> listOf(Requirement("lockscreen_bottom_text", "true"))
    key == Aod.KEY_AOD_DUO_CENTER_CONTENT -> listOf(Requirement(Aod.KEY_AOD_DUO_ENABLED, "true"))
    key == "systemui_slider_percentage_value_mode" -> listOf(Requirement(Ui.KEY_SLIDER_DISPLAY_MODE, "1", "3"))
    key == "systemui_control_center_slider_same_percentage_style_enabled" || key == Ui.KEY_SLIDER_TYPOGRAPHY ->
        listOf(Requirement(Ui.KEY_SLIDER_DISPLAY_MODE, "1", "2", "3"))
    key == "systemui_slider_percentage_follow_icon_color" -> listOf(Requirement(Ui.KEY_SLIDER_DISPLAY_MODE, "1", "2", "3"),
        Requirement("systemui_control_center_slider_same_percentage_style_enabled", "true"))
    key == "systemui_slider_percentage_popup_position" -> listOf(Requirement(Ui.KEY_SLIDER_DISPLAY_MODE, "2", "3"))
    key == "systemui_slider_percentage_popup_style" -> listOf(Requirement(Ui.KEY_SLIDER_DISPLAY_MODE, "2", "3"),
        Requirement("systemui_slider_percentage_popup_position", "1"))
    key == Ui.KEY_SLIDER_SIZE_PERCENT || key == Ui.KEY_SLIDER_WEIGHT ->
        listOf(Requirement(Ui.KEY_SLIDER_DISPLAY_MODE, "1", "2", "3"), Requirement(Ui.KEY_SLIDER_TYPOGRAPHY, "true"))
    key == Ui.KEY_VOLUME_APP_VOLUME || key == Ui.KEY_VOLUME_HEADSET_ANC ->
        listOf(Requirement(Platform.KEY_AOSP_VOLUME_PANEL, "false"))
    key == "systemui_volume_app_volume_percent_color" -> listOf(Requirement(Platform.KEY_AOSP_VOLUME_PANEL, "false"),
        Requirement(Ui.KEY_VOLUME_APP_VOLUME, "true"), Requirement("systemui_volume_app_volume_percent", "0", "1"))
    key.startsWith("systemui_volume_app_volume_") -> listOf(Requirement(Platform.KEY_AOSP_VOLUME_PANEL, "false"),
        Requirement(Ui.KEY_VOLUME_APP_VOLUME, "true"))
    key == Ui.KEY_GESTURE_BAR_RAISE_LAYOUT -> listOf(Requirement(Platform.KEY_HIDE_GESTURE_BAR, "true"))
    key == Ui.KEY_GESTURE_BAR_ATTACH_TRANSITION || key == Ui.KEY_GESTURE_BAR_AUTO_HIDE ||
        key == Platform.KEY_HIDE_GESTURE_BAR_RECENTS || key == Platform.KEY_HIDE_GESTURE_BAR_LAUNCHER ->
        listOf(Requirement(Platform.KEY_HIDE_GESTURE_BAR, "false"))
    key == Ui.KEY_NOTIFICATION_KEEP_TOGETHER -> listOf(Requirement(Ui.KEY_NOTIFICATION_UNGROUP, "true"))
    key == Platform.KEY_SECURITY_CENTER_DOCK_APP_SHORTCUTS_FREEFORM ->
        listOf(Requirement(Platform.KEY_SECURITY_CENTER_DOCK_APP_SHORTCUTS, "true"))
    key.startsWith("wm_") && key != Platform.KEY_WM_UNLOCK_MASTER -> listOf(Requirement(Platform.KEY_WM_UNLOCK_MASTER, "true"))
    key == "hyperos_indicator_haptics_enhanced" -> listOf(Requirement("back_gesture_enabled", "true"),
        Requirement(Back.KEY_BACK_GESTURE_HYPEROS_HAPTICS, "hyperos"))
    key.startsWith("back_gesture_") && key != "back_gesture_enabled" || key == "fullscreen_direct_back" ||
        key.startsWith("hyperos_") -> listOf(Requirement("back_gesture_enabled", "true"))
    key.startsWith("notification_header_weather_") && key != "notification_header_weather_enabled" ->
        listOf(Requirement("notification_header_weather_enabled", "true"))
    key.startsWith("systemui_cc_privacy_") && key != Ui.KEY_CC_PRIVACY_ENABLED ->
        listOf(Requirement(Ui.KEY_CC_PRIVACY_ENABLED, "true"))
    key == "phrase_clipboard_count" || key == "phrase_clipboard_days" -> listOf(Requirement("phrase_clipboard_limits", "true"))
    key == Desktop.KEY_ICON_THEME_COLOR -> listOf(Requirement(Desktop.KEY_ICON_THEME_MODE, "4"))
    key == "aosp_ime_raise_style" || key.startsWith("aosp_ime_nav_bar_") ->
        listOf(Requirement(Platform.KEY_AOSP_IME_ENABLED, "true"))
    else -> emptyList()
}
