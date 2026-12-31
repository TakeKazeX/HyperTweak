package com.takekazex.hypertweak.settings.contract

/** Persisted contract; values remain independent of storage and host implementations. */
object SystemUiSettingsKeys {
    const val DEFAULT_IMMEDIATE_MONET_REFRESH = true
    const val KEY_HIDE_FINGERPRINT = "hide_fingerprint"
    const val KEY_HIDE_FINGERPRINT_AOD = "hide_fingerprint_aod"
    const val KEY_HIDE_FINGERPRINT_LOCKSCREEN = "hide_fingerprint_lockscreen"
    const val KEY_HIDE_FINGERPRINT_APP_AUTH = "hide_fingerprint_app_auth"
    const val KEY_HIDE_LOCKSCREEN_STATUS_BAR = "hide_lockscreen_status_bar"
    const val KEY_LOCKSCREEN_SCRAMBLE_PIN = "systemui_lockscreen_scramble_pin"
    const val KEY_LOCKSCREEN_PIN_GLASS_KEYS = "systemui_lockscreen_pin_glass_keys"
    const val KEY_LOCKSCREEN_BOUNCER_FINGERPRINT = "systemui_lockscreen_bouncer_fingerprint"
    const val BOUNCER_FINGERPRINT_SYSTEM = 0
    /** The password page never listens; its keys take the sensor space. */
    const val BOUNCER_FINGERPRINT_OFF = 1
    /** A fingerprint page comes first and swaps with the password page. */
    const val BOUNCER_FINGERPRINT_FIRST = 2
    const val KEY_HIDE_LOCKSCREEN_DATE = "hide_lockscreen_date"
    const val KEY_LOCKSCREEN_BOTTOM_TEXT = "lockscreen_bottom_text"
    const val KEY_LOCKSCREEN_BOTTOM_TEXT_MODE = "lockscreen_bottom_text_mode"
    const val KEY_LOCKSCREEN_BOTTOM_TEXT_MASK = "lockscreen_bottom_text_mask"
    const val KEY_STATUS_BAR_CLOCK_SECONDS = "status_bar_clock_seconds"
    const val KEY_NOTIFICATION_HEADER_CLOCK_SECONDS = "notification_header_clock_seconds"
    const val KEY_NOTIFICATION_HEADER_HIDE_CARRIER = "notification_header_hide_carrier"
    const val KEY_NOTIFICATION_HEADER_HIDE_TIME = "notification_header_hide_time"
    const val KEY_NOTIFICATION_HEADER_HIDE_DATE = "notification_header_hide_date"
    const val KEY_NOTIFICATION_HEADER_DATE_ABOVE_TIME = "notification_header_date_above_time"
    const val KEY_NOTIFICATION_HEADER_DATE_ALIGNMENT = "notification_header_date_alignment"
    const val KEY_NOTIFICATION_HEADER_TIME_ALIGNMENT = "notification_header_time_alignment"
    const val KEY_NOTIFICATION_HEADER_TIME_SCALE = "notification_header_time_scale"
    const val KEY_NOTIFICATION_HEADER_WEATHER_ENABLED = "notification_header_weather_enabled"
    const val KEY_NOTIFICATION_HEADER_WEATHER_TYPE = "notification_header_weather_type"
    const val KEY_NOTIFICATION_HEADER_WEATHER_SECOND_TYPE = "notification_header_weather_second_type"
    const val KEY_NOTIFICATION_MONET_TEXT_COLOR = "notification_monet_text_color"
    const val KEY_NOTIFICATION_FONT_WEIGHT = "notification_font_weight"
    const val KEY_NOTIFICATION_ABSOLUTE_TIME = "notification_absolute_time"
    const val KEY_LOCKSCREEN_FINGERPRINT_AVOID = "lockscreen_fingerprint_avoid"
    const val KEY_LOCKSCREEN_CHARGING_DETAIL = "lockscreen_charging_detail"
    const val KEY_LOCKSCREEN_CHARGING_DETAIL_TWO_ROWS = "lockscreen_charging_detail_two_rows"
    const val KEY_LOCKSCREEN_CHARGING_DETAIL_FIELDS = "lockscreen_charging_detail_fields"
    const val KEY_LOCKSCREEN_CHARGING_DETAIL_INTERVAL_MS = "lockscreen_charging_detail_interval_ms"
    const val KEY_GESTURE_BAR_RAISE_LAYOUT = "gesture_bar_raise_layout"
    const val KEY_GESTURE_BAR_ATTACH_TRANSITION = "gesture_bar_attach_transition"
    const val KEY_GESTURE_BAR_AUTO_HIDE = "gesture_bar_auto_hide"
    const val KEY_SLIDER_DISPLAY_MODE = "systemui_slider_percentage_display_mode"
    const val KEY_SLIDER_VALUE_MODE = "systemui_slider_percentage_value_mode"
    const val KEY_SLIDER_POPUP_STYLE = "systemui_slider_percentage_popup_style"
    const val KEY_SLIDER_POPUP_POSITION = "systemui_slider_percentage_popup_position"
    const val KEY_SLIDER_SHOW_PERCENTAGE = "systemui_control_center_slider_show_percentage_enabled"
    const val KEY_SLIDER_SAME_PERCENTAGE_STYLE = "systemui_control_center_slider_same_percentage_style_enabled"
    const val KEY_SLIDER_FOLLOW_ICON_COLOR = "systemui_slider_percentage_follow_icon_color"
    const val KEY_SLIDER_TYPOGRAPHY = "systemui_slider_percentage_typography"
    const val KEY_SLIDER_SIZE_PERCENT = "systemui_slider_percentage_size_percent"
    const val KEY_SLIDER_WEIGHT = "systemui_slider_percentage_weight"
    // Control Center corner-radius overrides. Each group keeps its own dp value (Float);
    // 0 means "no override" (follow the system design), any positive value is applied as the
    // GradientDrawable/outline corner radius of the corresponding control center element.
    // The hooker converts dp → px at hook time (plugins expect px for these APIs).
    const val KEY_CC_CORNER_ENABLED = "systemui_control_center_corner_enabled"
    const val KEY_CC_CORNER_SLIDER = "systemui_control_center_corner_slider_dp"
    const val KEY_CC_CORNER_TILE = "systemui_control_center_corner_tile_dp"
    const val KEY_CC_CORNER_CARD = "systemui_control_center_corner_card_dp"
    const val KEY_CC_CORNER_DEVICE = "systemui_control_center_corner_device_dp"
    const val KEY_CC_CORNER_MEDIA = "systemui_control_center_corner_media_dp"
    const val KEY_CC_TILE_MESSAGE_DURATION_MS = "systemui_control_center_tile_message_duration_ms"
    const val KEY_CC_TOP_CARD_ORDER = "systemui_control_center_top_card_order"
    const val KEY_CC_MAIN_CONTENT_ORDER = "systemui_control_center_main_content_order"
    const val KEY_CC_EDIT_ENABLED = "systemui_control_center_edit_enabled"
    const val KEY_CC_RESIZE_ENABLED = "systemui_control_center_resize_enabled"
    const val KEY_CC_CARD_SIZES = "systemui_control_center_card_sizes"
    const val KEY_CC_SIZE_MEDIA = "systemui_control_center_size_media"
    const val KEY_CC_SIZE_BRIGHTNESS = "systemui_control_center_size_brightness"
    const val KEY_CC_SIZE_VOLUME = "systemui_control_center_size_volume"
    const val KEY_CC_SIZE_DEVICE = "systemui_control_center_size_device"
    const val KEY_CC_DEVICE_CENTER_SINGLE_ROW = "systemui_cc_device_center_single_row"
    const val KEY_CC_HIDE_EDIT_BUTTON = "systemui_cc_hide_edit_button"
    const val KEY_CC_HIDE_SECURITY_FOOTER = "systemui_cc_hide_security_footer"
    const val KEY_CC_EXTRA_DIM_ICON_FIX = "systemui_control_center_extra_dim_icon_fix"
    const val KEY_CC_CELLULAR_FIVEG_TOGGLE = "systemui_cellular_detail_5g_toggle"
    const val KEY_CC_FIVEG_TILE = "systemui_control_center_5g_tile"
    const val KEY_CONTROL_CENTER_UNLOCK_CLASSIC_STYLE = "systemui_control_center_unlock_classic_style"
    const val KEY_VOLUME_APP_VOLUME = "systemui_volume_app_volume"
    const val KEY_VOLUME_APP_VOLUME_AUTO_EXPAND = "systemui_volume_app_volume_auto_expand"
    const val KEY_VOLUME_APP_VOLUME_PERCENT_COLOR = "systemui_volume_app_volume_percent_color"
    /** App column percentage: [APP_VOLUME_PERCENT_INSIDE], [APP_VOLUME_PERCENT_OUTSIDE] or [APP_VOLUME_PERCENT_HIDDEN]. */
    const val KEY_VOLUME_APP_VOLUME_PERCENT = "systemui_volume_app_volume_percent"
    const val KEY_VOLUME_HEADSET_ANC = "systemui_volume_headset_anc"
    const val APP_VOLUME_PERCENT_INSIDE = 0
    const val APP_VOLUME_PERCENT_OUTSIDE = 1
    const val APP_VOLUME_PERCENT_HIDDEN = 2
    const val KEY_CC_TILE_CARD_SPECS = "systemui_control_center_tile_card_specs"
    const val KEY_IMMEDIATE_MONET_REFRESH = "immediate_monet_refresh"
    const val KEY_MEDIA_CARD_HIDE_APP_ICON = "media_card_hide_app_icon"
    const val KEY_MEDIA_CARD_HIDE_DEVICE_SWITCH = "media_card_hide_device_switch"
    const val KEY_MEDIA_CARD_SWIPE = "media_card_swipe"
    const val KEY_MEDIA_CARD_CAROUSEL_STYLE = "media_card_carousel_style"
    /** Media card on the full-screen AOD: host's short card, or expanded with minute/continuous progress. */
    const val KEY_MEDIA_CARD_AOD_MODE = "media_card_aod_mode"
    const val MEDIA_CARD_AOD_NATIVE = 0
    const val MEDIA_CARD_AOD_MINUTE = 1
    const val MEDIA_CARD_AOD_REALTIME = 2
    const val KEY_LOCKSCREEN_ALL_NOTIFICATIONS = "lockscreen_all_notifications"
    const val KEY_LOCKSCREEN_KEEP_NOTIFICATIONS = "lockscreen_keep_notifications"
    const val KEY_NOTIFICATION_MORE_SETTINGS = "notification_more_settings"
    const val KEY_NOTIFICATION_BADGE = "notification_badge"
    const val KEY_NOTIFICATION_ICON_FILTER_MODE = "notification_icon_filter_mode"
    const val KEY_NOTIFICATION_WHITELIST_BYPASS = "notification_float_whitelist_bypass"
    const val KEY_NOTIFICATION_EXPAND_GROUPS = "notification_expand_groups"
    const val KEY_NOTIFICATION_UNGROUP = "notification_ungroup"
    const val KEY_NOTIFICATION_KEEP_TOGETHER = "notification_keep_together"
    const val KEY_NOTIFICATION_GROUP_CONVERSATION_ICON = "notification_group_conversation_icon"
    const val KEY_NOTIFICATION_PINNED_APPS = "notification_pinned_apps"
    const val KEY_NOTIFICATION_EXPANDED_APPS = "notification_expanded_apps"
    const val KEY_NOTIFICATION_SINK_SILENT = "notification_sink_silent"
    const val KEY_NOTIFICATION_MINI_WINDOW = "notification_mini_window"
    const val KEY_NOTIFICATION_HEADS_UP_MINI_BAR_HIDDEN = "notification_heads_up_mini_bar_hidden"
    const val KEY_NOTIFICATION_BLOCK_FOLD = "notification_block_fold"
    const val KEY_CC_HIDE_SUPER_ISLAND = "systemui_cc_hide_super_island"
    // Control-center header carrier block (`ControlCenterHeaderHooker`, `CarrierRenderer`):
    //   KEY_CC_CARRIER_LEFT              — 开关 1: draw the carrier label on the leading edge.
    //   KEY_CC_HIDE_DATE                 — 开关 2: hide the control center date; also the enabling
    //                                      switch of 开关 3/4 (a disabled parent greys them out).
    //   KEY_CC_CARRIER_TWO_LINE          — 开关 3: two rows, [signal] carrier [type/WiFi].
    //   KEY_CC_CARRIER_SHOW_NON_DATA_TYPE— 开关 4: also draw the non-data SIM's type.
    const val KEY_CC_CARRIER_LEFT = "systemui_cc_carrier_left"
    const val KEY_CC_HIDE_DATE = "systemui_cc_hide_date"
    const val KEY_CC_NETWORK_FIRST_ROW = "systemui_cc_network_first_row"
    const val KEY_CC_CARRIER_TWO_LINE = "systemui_cc_carrier_two_line"
    const val KEY_CC_ICON_ROW_OVERRIDES = "systemui_cc_icon_row_overrides"
    /** 0 per-slot ([KEY_CC_ICON_ROW_OVERRIDES]), 1 every offered slot in the first row, 2 in the second. */
    const val KEY_CC_ICON_ROW_MODE = "systemui_cc_icon_row_mode"
    const val KEY_CC_CARRIER_SHOW_NON_DATA_TYPE = "systemui_cc_carrier_show_non_data_type"
    const val KEY_CC_CARRIER_SHOW_BADGE = "systemui_cc_carrier_show_badge"
    const val KEY_CC_CARRIER_BADGE_ONE = "systemui_cc_carrier_badge_one"
    const val KEY_CC_CARRIER_BADGE_TWO = "systemui_cc_carrier_badge_two"
    const val KEY_CC_PRIVACY_ENABLED = "systemui_cc_privacy_enabled"
    const val KEY_CC_PRIVACY_CENTER = "systemui_cc_privacy_center"
    const val KEY_CC_PRIVACY_BACKGROUND = "systemui_cc_privacy_background"
    const val KEY_CC_PRIVACY_COLORED = "systemui_cc_privacy_colored"
    const val KEY_CC_PRIVACY_NAMES = "systemui_cc_privacy_names"
    const val KEY_CC_PRIVACY_ALL_APPS = "systemui_cc_privacy_all_apps"
    const val KEY_CC_PRIVACY_ARROW = "systemui_cc_privacy_arrow"
    const val KEY_CC_PRIVACY_DOT = "systemui_cc_privacy_dot"
    const val KEY_CC_PRIVACY_ICON_SIZE = "systemui_cc_privacy_icon_size"
    const val KEY_CC_PRIVACY_TEXT_SIZE = "systemui_cc_privacy_text_size"
    const val KEY_CC_PRIVACY_OFFSET = "systemui_cc_privacy_offset"
    const val KEY_CC_BATTERY_PERCENT_STYLE = "systemui_cc_battery_percent_style"
    const val KEY_CC_BATTERY_PERCENT_OUTSIDE = "systemui_cc_battery_percent_outside"
    const val KEY_CC_BATTERY_PERCENT_LEFT = "systemui_cc_battery_percent_left"
    const val KEY_CC_ROTATION_LOCK_ICON = "systemui_cc_rotation_lock_icon"
    // OS4 material style glass tuning (Settings → Display → Visual style, 材质风格). The
    // SystemUI hook intercepts the blur/blend resources behind 清透磨砂 and 柔光玻璃.
    const val KEY_GLASS_TUNER_ENABLED = "glass_tuner_enabled"
    const val KEY_GLASS_TUNER_BLEND_ALPHA = "glass_tuner_blend_alpha"
    const val KEY_GLASS_TUNER_BLEND_LIGHTNESS = "glass_tuner_blend_lightness"
    const val KEY_GLASS_TUNER_RADIUS_SCALE = "glass_tuner_radius_scale"
    const val KEY_GLASS_TUNER_GLASS_OPACITY = "glass_tuner_glass_opacity"
    /**
     * Glass tone multiplier (0.0..2.0, 1.0 = original). Scales the shader's base cast —
     * luminance mix, brightness and blurred-backdrop saturation — that survives at zero
     * opacity and reads as a grey, heavy look; lower is lighter and more see-through.
     */
    const val KEY_GLASS_TUNER_GLASS_TONE = "glass_tuner_glass_tone"
}
