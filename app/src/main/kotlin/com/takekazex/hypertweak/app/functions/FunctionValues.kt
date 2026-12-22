package com.takekazex.hypertweak.app.functions

import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.CameraLegendaryMomentMode
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes
import com.takekazex.hypertweak.settings.contract.ImeLayout
import com.takekazex.hypertweak.settings.contract.LauncherDesktopKeys
import com.takekazex.hypertweak.settings.contract.MarketSettingsKeys
import com.takekazex.hypertweak.settings.contract.NotificationIconLevel
import com.takekazex.hypertweak.settings.contract.PhraseSettingsKeys
import com.takekazex.hypertweak.settings.contract.SliderPercentageTypography
import com.takekazex.hypertweak.settings.contract.TileStateMessageDuration
import com.takekazex.hypertweak.settings.contract.debug.DebugSetting
import com.takekazex.hypertweak.ui.page.systemui.controlcenter.CornerKind
import com.takekazex.hypertweak.ui.page.systemui.notification.notificationIconLevelLabel

/** The public vocabulary can differ from the persisted representation. */
internal class FunctionValues(
    val type: String,
    val decode: (String) -> Any?,
    val encode: (Any) -> String = Any::toString,
    val options: List<ValueOption> = emptyList(),
    /** Accepted input in words, for values without [options]. */
    val range: String = "",
)

private fun choices(options: List<ValueOption>, type: String = "choice") = FunctionValues(type,
    { text -> options.firstOrNull { it.token == text }?.stored },
    { value -> options.firstOrNull { it.stored == value }?.token ?: value.toString() }, options)

private fun choices(vararg options: Triple<String, Any, Int>) =
    choices(options.map { (token, stored, label) -> ValueOption(token, stored, text(label)) })

private fun indexed(labels: List<Int>, first: Int = 0) =
    choices(labels.mapIndexed { index, label -> ValueOption("${index + first}", index + first, text(label)) })

private fun sizes(element: ControlCenterSizes.Element) =
    choices(listOf(ValueOption("system", "", text(R.string.cc_size_follow_system))) + element.presets.map { size ->
        ValueOption(size.token, size.token, text(R.string.cc_size_option, size.cols, size.rows))
    })

private fun integer(range: IntRange, unit: String = "") = FunctionValues("number", { text ->
    text.toIntOrNull()?.takeIf { it in range }
}, range = "integer $range$unit")

private fun decimal(range: ClosedFloatingPointRange<Float>, unit: String = "") = FunctionValues("number", { text ->
    text.toFloatOrNull()?.takeIf { it.isFinite() && it in range }
}, range = "decimal $range$unit")

private val toggle = FunctionValues("switch", String::toBooleanStrictOrNull)
private val color = FunctionValues("color", { text ->
    text.takeIf { it.matches(Regex("#[a-fA-F0-9]{6}")) }?.drop(1)?.toInt(16)?.or(0xff000000.toInt())
}, { "#%06X".format((it as Int) and 0xffffff) }, range = "#RRGGBB")

private fun unit(key: String) = when {
    key.endsWith("_dp") || key == "icon_duo_size" || key.startsWith("icon_tuner_wifi_padding_") -> " (dp)"
    key.endsWith("_percent") || key.startsWith("icon_duo_") && key.endsWith("_scale") ||
        key == "battery_auto_power_save_threshold" -> " (percent)"
    else -> ""
}

// These rows involve device operations, security or privacy controls, diagnostic switches,
// or data that should only be edited in the app. Never expose the debug inventory directly.
private val interactiveOnly = setOf(
    "analytics_block_telemetry", "record_logs", "back_gesture_upstream_detection_disabled",
    "camera_masterlive_video_size_probe", "community_block_detection", "community_device_modify",
    "pa_model_spoof", "system_force_screenshot", "extend_unlock_fix", "sms_auto_copy_code",
    "guard_provider_disable_environment_check", "mitrust_disable_risk_monitoring",
    "securitycenter_bypass_usb_install_network_verify", "securitycenter_disable_root_scan_item",
    "securitycenter_disable_safepay_auto_scan", "securitycenter_disable_usb_install_intercept",
    "securitycenter_skip_local_su_check", "securitycenter_permission_warning_mode",
    "systemui_cc_hide_security_footer", "systemui_lockscreen_scramble_pin", "securitycenter_app_lock_scramble_pin",
    "screenshot_copy_to_clipboard", "phrase_allow_ime_history", "lockscreen_all_notifications",
    "app_details_allow_disable", "remove_gms_restriction", "unlock_passkey", "camera_content_credential",
    "aosp_ime_fullscreen", "aosp_ime_miui_ime_list", "system_freeform_copy_direct_command",
    "system_freeform_copy_direct_location", "system_freeform_copy_direct_tracking",
)

internal fun DebugSetting.functionValues(bit: Int?, labels: List<Int>?): FunctionValues? {
    if (key in interactiveOnly || key.startsWith("package_manager_")) return null
    if (bit != null) return toggle
    booleanLabels[key]?.let { (off, on) -> return choices(Triple("false", false, off), Triple("true", true, on)) }
    (indexedLabels[key] ?: labels)?.let { return indexed(it) }
    return when (key) {
        "market_default_page" -> choices(Triple("home", MarketSettingsKeys.DEFAULT_PAGE_HOME, R.string.market_default_page_home),
            Triple("mine", MarketSettingsKeys.DEFAULT_PAGE_MINE, R.string.market_default_page_mine),
            Triple("updates", MarketSettingsKeys.DEFAULT_PAGE_UPDATE, R.string.market_default_page_update))
        "camera_legendary_moment_mode" -> choices(CameraLegendaryMomentMode.MODES.toList().zip(listOf(
            R.string.camera_unlock_legendary_moment_off, R.string.camera_unlock_legendary_moment_leica,
            R.string.camera_unlock_legendary_moment_legendary)) { mode, label -> ValueOption(mode, mode, text(label)) })
        "aosp_ime_nav_bar_start", "aosp_ime_nav_bar_end" -> choices(
            Triple("hide_keyboard", ImeLayout.BUTTON_HIDE_IME, R.string.ime_nav_key_hide),
            Triple("switch_keyboard", ImeLayout.BUTTON_IME_SWITCHER, R.string.ime_nav_key_switch),
            Triple("none", ImeLayout.BUTTON_NONE, R.string.ime_nav_key_none))
        "systemui_control_center_size_brightness", "systemui_control_center_size_volume" -> sizes(ControlCenterSizes.Element.SLIDER)
        "systemui_control_center_size_media" -> sizes(ControlCenterSizes.Element.MEDIA)
        "systemui_control_center_size_device" -> sizes(ControlCenterSizes.Element.DEVICE)
        "systemui_control_center_card_sizes" -> sizes(ControlCenterSizes.Element.CARD)
        "floating_bar_style" -> choices(Triple("standard", 0, R.string.appearance_bar_style_miuix),
            Triple("miuix_floating", 1, R.string.appearance_bar_style_miuix_floating),
            Triple("ios_liquid", 2, R.string.appearance_bar_style_ios))
        "theme_seed_color" -> FunctionValues("color", {
            if (it == "system") 0 else color.decode(it)
        }, { if (it == 0) "system" else color.encode(it) }, range = "system or #RRGGBB")
        "hyperos_indicator_style" -> choices(listOf(ValueOption("aosp", 0) { "AOSP" }, ValueOption("hyperos", 1) { "HyperOS" },
            ValueOption("blur", 2, text(R.string.back_indicator_material_title))))
        "hyperos_indicator_haptics" -> choices(listOf(ValueOption("aosp", 0) { "AOSP" }, ValueOption("hyperos", 1) { "HyperOS" },
            ValueOption("none", 2, text(R.string.back_gesture_haptics_none))))
        "launcher_recents_hide_status_bar" -> choices(Triple("system", 0, R.string.recents_status_bar_system),
            Triple("show", 1, R.string.recents_status_bar_show), Triple("hide", 2, R.string.recents_status_bar_hide))
        "icon_signal_style" -> choices(Triple("normal", 0, R.string.icon_signal_style_normal),
            Triple("stacked", 1, R.string.icon_signal_style_stacked), Triple("duo", 2, R.string.icon_signal_style_duo))
        "aod_percent_position" -> choices(Triple("left", 0, R.string.aod_icons_percent_left),
            Triple("right", 1, R.string.aod_icons_percent_right), Triple("duo_center", 2, R.string.aod_icons_percent_duo_center))
        "aod_duo_center_content" -> choices(Triple("battery", 0, R.string.aod_icons_duo_center_battery),
            Triple("signal", 1, R.string.aod_icons_duo_center_signal))
        "power_button_long_press_action" -> choices(
            Triple("system", 0, R.string.tweaks_power_button_action_follow_system),
            Triple("circle_to_search", 1, R.string.tweaks_action_circle_to_search),
            Triple("assistant", 2, R.string.tweaks_action_default_assistant),
            Triple("google_lens", 3, R.string.tweaks_action_google_lens))
        "systemui_control_center_tile_message_duration_ms" -> FunctionValues("number", { value ->
            value.toIntOrNull()?.takeIf { it == TileStateMessageDuration.normalize(it) }
        }, range = "integer 0..5000 (ms), step 100")
        "phrase_clipboard_count" -> choices(PhraseSettingsKeys.clipboardCounts.map {
            ValueOption("$it", it, text(R.string.phrase_clipboard_count_item, it)) })
        "phrase_clipboard_days" -> choices(PhraseSettingsKeys.clipboardDays.toList().zip(listOf(
            R.string.phrase_clipboard_three_days, R.string.phrase_clipboard_week, R.string.phrase_clipboard_month,
            R.string.phrase_clipboard_three_months)) { days, label -> ValueOption("$days", days, text(label)) })
        "notification_icon_filter_mode" -> choices(NotificationIconLevel.OPTIONS.map {
            ValueOption("$it", it, text(notificationIconLevelLabel(it))) })
        "lockscreen_charging_detail_interval_ms" -> choices(Triple("1000", 1000, R.string.charging_interval_1s),
            Triple("2000", 2000, R.string.charging_interval_2s), Triple("3000", 3000, R.string.charging_interval_3s),
            Triple("5000", 5000, R.string.charging_interval_5s))
        "notification_header_weather_second_type" -> indexed(secondWeatherLabels, first = -1)
        "statusbar_region_sampling" -> FunctionValues("switch",
            { it.toBooleanStrictOrNull()?.let { on -> if (on) 1 else 0 } }, { (it == 1).toString() })
        "home_icon_size_percent" -> FunctionValues("number", { value ->
            value.toIntOrNull()?.takeIf(LauncherDesktopKeys::validPercent)
        }, range = "integer 50..150 (percent), or -1 for the launcher's own size")
        "home_icon_theme_color" -> color
        "systemui_slider_percentage_size_percent" ->
            integer(SliderPercentageTypography.MIN_SIZE_PERCENT..SliderPercentageTypography.MAX_SIZE_PERCENT, " (percent)")
        "systemui_slider_percentage_weight" -> integer(SliderPercentageTypography.MIN_WEIGHT..SliderPercentageTypography.MAX_WEIGHT)
        "systemui_cc_privacy_icon_size" -> integer(16..32)
        "systemui_cc_privacy_text_size" -> integer(9..20)
        "systemui_cc_privacy_offset" -> integer(-16..24)
        "icon_tuner_type_weight" -> integer(100..900)
        "icon_tuner_type_size_percent" -> decimal(50f..150f, " (percent)")
        "glass_tuner_blend_alpha", "glass_tuner_glass_opacity" -> decimal(0f..1f)
        "glass_tuner_blend_lightness", "glass_tuner_radius_scale", "glass_tuner_glass_tone" -> decimal(0f..2f)
        else -> when {
            key.startsWith("icon_tuner_slot_") -> choices(listOf("system", "visible", "status_bar", "control_center", "hidden")
                .mapIndexed { mode, token -> ValueOption(token, mode, text(slotLabel(mode))) })
            type == "Boolean" -> toggle
            type == "Int" -> range?.let { integer(it, unit(key)) }
            CornerKind.entries.any { it.key == key } -> FunctionValues("number", { value ->
                value.toIntOrNull()?.toFloat()?.takeIf { it in 0f..100f }
            }, { (it as Float).toInt().toString() }, range = "integer 1..100 (dp, the element's size caps the maximum), or 0 for the system radius")
            type == "Float" -> floatRange?.let { decimal(it, unit(key)) }
            else -> null
        }
    }
}
