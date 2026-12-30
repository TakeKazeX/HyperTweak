package com.takekazex.hypertweak.settings.contract.debug

import com.takekazex.hypertweak.settings.contract.CameraLegendaryMomentMode
import org.json.JSONArray
import org.json.JSONObject

/** Explicit public inventory. Internal bookkeeping and unknown/retired keys are never writable. */
internal data class DebugSetting(val key: String, val type: String, val default: Any?) {
    val sensitive: Boolean get() = type == "StringSet" || key.contains("url") || key.contains("packages") ||
        key.contains("order") || key.contains("custom") || key.contains("spoof_")
    val writable: Boolean get() = type != "Unknown"
    val range: IntRange? get() = when {
        key == com.takekazex.hypertweak.settings.contract.LauncherDesktopKeys.KEY_ICON_THEME_MODE -> 0..4
        key.startsWith("icon_tuner_slot_") -> 0..4
        key.startsWith("icon_airplane_label_") -> com.takekazex.hypertweak.settings.contract.AirplaneLabelMode.RANGE
        key == "opened_folder_columns" -> 3..5
        key == "icon_net_speed_layout" -> com.takekazex.hypertweak.settings.contract.NetworkSpeedLayout.entries.indices
        key == "icon_net_speed_content" -> com.takekazex.hypertweak.settings.contract.NetworkSpeedContent.entries.indices
        key == "icon_net_speed_text_size_percent" -> com.takekazex.hypertweak.settings.contract.NetworkSpeedOptions.TEXT_SIZE_RANGE_PERCENT
        key == "icon_net_speed_row_spacing_percent" -> com.takekazex.hypertweak.settings.contract.NetworkSpeedOptions.ROW_SPACING_RANGE_PERCENT
        key == "icon_net_speed_weight" -> com.takekazex.hypertweak.settings.contract.NetworkSpeedOptions.WEIGHT_RANGE
        key == "icon_net_speed_arrow" -> com.takekazex.hypertweak.settings.contract.NetworkSpeedArrow.entries.indices
        key == "icon_net_speed_precision" -> com.takekazex.hypertweak.settings.contract.NetworkSpeedPrecision.entries.indices
        key == "icon_net_speed_unit" -> com.takekazex.hypertweak.settings.contract.NetworkSpeedUnit.entries.indices
        key == "icon_net_speed_slow_threshold_kb" -> com.takekazex.hypertweak.settings.contract.NetworkSpeedOptions.THRESHOLD_RANGE_KB
        key == "icon_net_speed_interval" -> com.takekazex.hypertweak.settings.contract.NetworkSpeedOptions.INTERVAL_RANGE
        key in setOf("securitycenter_dock_predict_limit", "statusbar_notif_icon_max") -> 0..15
        key in setOf("securitycenter_low_battery_mode", "securitycenter_permission_warning_mode", "securitycenter_anti_peeping_mode", "securitycenter_sidebar_mode",
            "app_blur_mode", "theme_mode", "icon_left_container_mode", "systemui_cc_battery_percent_style",
            "icon_sim_one_visibility", "icon_sim_two_visibility", "icon_non_default_sim_visibility",
            "systemui_volume_app_volume_percent", "systemui_cc_icon_row_mode") -> 0..2
        key == "systemui_volume_app_volume_percent_color" -> com.takekazex.hypertweak.settings.contract.AppVolumePercentColor.entries.indices
        key == "icon_cc_carrier_name_hiding" -> com.takekazex.hypertweak.settings.contract.CarrierRowVisibility.RANGE
        key == "power_button_long_press_action" -> 0..3
        key == "battery_auto_power_save_threshold" -> com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys.MIN_BATTERY_AUTO_POWER_SAVE_THRESHOLD..com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys.MAX_BATTERY_AUTO_POWER_SAVE_THRESHOLD
        key == "volume_key_step_count" -> 1..100
        key == "volume_key_step_scope" -> 0..1
        key == "icon_stacked_signal_style" -> 0..2
        key in setOf("aod_duo_center_content", "aosp_ime_raise_style", "floating_bar_style", "app_ui_style",
            "icon_duo_expanded", "icon_duo_expanded_signal_style", "icon_stacked_type_label_style", "icon_tuner_mobile_row_style", "statusbar_region_sampling",
            "icon_left_keyguard_carrier") -> 0..1
        key in setOf("predictive_back_style", "lockscreen_fingerprint_avoid", "systemui_lockscreen_bouncer_fingerprint",
            "notification_header_date_alignment", "notification_header_time_alignment",
            "aod_percent_position") -> 0..2
        key == "notification_header_weather_second_type" -> -1..3
        key in setOf("icon_tuner_position", "icon_tuner_wifi_standard_mode", "icon_tuner_cellular_type_order", "icon_cellular_roam_mode", "notification_header_weather_type") -> 0..3
        key == "systemui_control_center_tile_message_duration_ms" -> 0..5000
        key == "lockscreen_charging_detail_interval_ms" -> 1000..10000
        key == "icon_duo_size" -> 16..32
        key == "icon_stacked_size_percent" -> com.takekazex.hypertweak.settings.contract.StackedSpacing.SIZE_RANGE_PERCENT
        key.startsWith("icon_duo_") && key.endsWith("_scale") -> 50..150
        key == "update_check_interval" -> 0..3
        key == "debug_log_level" -> 2..7
        else -> null
    }

    val floatRange: ClosedFloatingPointRange<Float>? get() = when {
        key == "page_scale" -> 0.85f..1.15f
        key == "notification_header_time_scale" -> com.takekazex.hypertweak.settings.contract.NotificationHeaderModel.MIN_TIME_SCALE..com.takekazex.hypertweak.settings.contract.NotificationHeaderModel.MAX_TIME_SCALE
        key.startsWith("systemui_control_center_corner_") -> 0f..100f
        key.startsWith("glass_tuner_") -> 0f..3f
        key == "icon_tuner_stacked_weight" -> 0f..1f
        key == "icon_stacked_bar_gap_dp" -> com.takekazex.hypertweak.settings.contract.StackedSpacing.BAR_GAP_RANGE_DP
        key == "icon_stacked_type_gap_dp" -> com.takekazex.hypertweak.settings.contract.StackedSpacing.TYPE_GAP_RANGE_DP
        key == "icon_duo_margin_start_dp" -> com.takekazex.hypertweak.settings.contract.DuoSpacing.MARGIN_START_RANGE_DP
        key.startsWith("icon_stacked_margin_") -> com.takekazex.hypertweak.settings.contract.StackedSpacing.MARGIN_RANGE_DP
        key == "icon_stacked_vertical_offset_dp" -> com.takekazex.hypertweak.settings.contract.StackedSpacing.VERTICAL_OFFSET_RANGE_DP
        key.startsWith("icon_cellular_type_margin_") -> com.takekazex.hypertweak.settings.contract.StackedSpacing.TYPE_MARGIN_RANGE_DP
        key.startsWith("icon_tuner_wifi_padding_") -> 0f..24f
        else -> null
    }

    fun decode(raw: Any): Any {
        require(writable) { "READ_ONLY_SETTING: $key" }
        val value: Any = when (type) {
            "Boolean" -> (raw as? Boolean) ?: error("TYPE_MISMATCH: $key")
            "Int" -> {
                require(raw is Int || raw is Long) { "TYPE_MISMATCH: $key" }
                (raw as Number).toLong().also { require(it in Int.MIN_VALUE..Int.MAX_VALUE) { "OUT_OF_RANGE: $key" } }.toInt()
            }
            "Float" -> {
                require(raw is Number) { "TYPE_MISMATCH: $key" }
                raw.toFloat().also { require(it.isFinite()) { "OUT_OF_RANGE: $key" } }
            }
            "String" -> (raw as? String)?.also { require(it.length <= 16_384) { "VALUE_TOO_LARGE: $key" } }
                ?: error("TYPE_MISMATCH: $key")
            "StringSet" -> {
                require(raw is JSONArray && raw.length() <= 256) { "TYPE_MISMATCH: $key" }
                (0 until raw.length()).map { index ->
                    (raw.get(index) as? String)?.also { require(it.length <= 512) { "VALUE_TOO_LARGE: $key" } }
                        ?: error("TYPE_MISMATCH: $key")
                }.toSet()
            }
            else -> error("READ_ONLY_SETTING: $key")
        }
        if (value is Float) floatRange?.let { require(value in it) { "OUT_OF_RANGE: $key" } }
        if (value is Int) range?.let { require(value in it) { "OUT_OF_RANGE: $key" } }
        if (key == "update_channel") require(value in setOf("stable", "ci")) { "INVALID_UPDATE_CHANNEL" }
        if (key == "update_proxy_mode") require(value in setOf("official", "third_party")) { "INVALID_PROXY_MODE" }
        if (key in setOf("aosp_ime_nav_bar_start", "aosp_ime_nav_bar_end"))
            require(value in setOf("back", "home_handle", "ime_switcher", "space")) { "INVALID_IME_BUTTON" }
        if (key == "camera_legendary_moment_mode") require(value in CameraLegendaryMomentMode.MODES) { "INVALID_CAMERA_MODE" }
        return value
    }

    fun describe() = JSONObject().put("key", key).put("type", type)
        .put("default", jsonValue(default)).put("writable", writable).put("sensitive", sensitive)
        .put("range", range?.let { JSONArray(listOf(it.first, it.last)) } ?: JSONObject.NULL)
        .put("float_range", floatRange?.let { JSONArray(listOf(it.start.toDouble(), it.endInclusive.toDouble())) } ?: JSONObject.NULL)
        .put("limits", JSONObject().put("string_chars", 16_384).put("set_items", 256))

    companion object {
        fun jsonValue(value: Any?): Any = when (value) {
            null -> JSONObject.NULL
            is Set<*> -> JSONArray(value.toList())
            else -> value
        }
    }
}
