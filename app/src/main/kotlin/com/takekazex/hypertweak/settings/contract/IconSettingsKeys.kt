package com.takekazex.hypertweak.settings.contract

/** Persisted contract; values remain independent of storage and host implementations. */
object IconSettingsKeys {
    const val KEY_ICON_SIGNAL_STYLE = "icon_signal_style"
    const val KEY_ICON_HIDE_CELLULAR_ACTIVITY = "icon_hide_cellular_activity"
    const val KEY_ICON_HIDE_CELLULAR_TYPE = "icon_hide_cellular_type"
    const val KEY_ICON_CELLULAR_ROAM_MODE = "icon_cellular_roam_mode"
    const val KEY_ICON_HIDE_CELLULAR_ROAM = "icon_hide_cellular_roam"
    const val KEY_ICON_HIDE_CELLULAR_ROAM_GLOBAL = "icon_hide_cellular_roam_global"
    const val KEY_ICON_HIDE_CELLULAR_SMALL_ROAM = "icon_hide_cellular_small_roam"
    const val KEY_ICON_HIDE_CELLULAR_VOWIFI = "icon_hide_cellular_vowifi"
    const val KEY_ICON_HIDE_CELLULAR_VOLTE = "icon_hide_cellular_volte"
    const val KEY_ICON_HIDE_CELLULAR_VOLTE_NO_SERVICE = "icon_hide_cellular_volte_no_service"
    const val KEY_ICON_HIDE_CELLULAR_SPEECH_HD = "icon_hide_cellular_speech_hd"
    const val KEY_ICON_HIDE_WIFI_ACTIVITY = "icon_hide_wifi_activity"
    const val KEY_ICON_HIDE_WIFI_TYPE = "icon_hide_wifi_type"
    const val KEY_ICON_HIDE_WIFI_UNAVAILABLE = "icon_hide_wifi_unavailable"
    const val KEY_ICON_WIFI_ACTIVITY_RIGHT = "icon_wifi_activity_right"
    // Hide the cellular icon of the non-default SIM when multiple SIMs are active.
    const val KEY_ICON_HIDE_NON_DEFAULT_SIM = "icon_hide_non_default_sim"
    const val KEY_ICON_HIDE_SIM_AUTO = "icon_hide_sim_auto"
    const val KEY_ICON_HIDE_SIM_ONE = "icon_hide_sim_one"
    const val KEY_ICON_HIDE_SIM_TWO = "icon_hide_sim_two"
    const val KEY_ICON_SIM_ONE_VISIBILITY = "icon_sim_one_visibility"
    const val KEY_ICON_SIM_TWO_VISIBILITY = "icon_sim_two_visibility"
    const val KEY_ICON_NON_DEFAULT_SIM_VISIBILITY = "icon_non_default_sim_visibility"
    // Hide the whole mobile signal icon (signal bars and network type) while WiFi is the connected
    // default network. Applies to the native cellular row and, when stacked signal is enabled, to
    // the module-owned stacked slot as well.
    const val KEY_ICON_HIDE_MOBILE_ON_WIFI = "icon_hide_mobile_on_wifi"
    // Cellular type display, ported from Hyper Helper's `CellularTypeIcon` (keys match upstream
    // f32.m/q/r). Forces the single-carrier type text and/or a custom type name.
    const val KEY_ICON_CELLULAR_TYPE_SINGLE = "icon_tuner_cellular_type_single"
    // Separate type label position (IconSettingsPreferencePolicy.TYPE_ORDER_*). Under stacked
    // signal it orders the bars against the native `mobile` slot instead.
    const val KEY_ICON_CELLULAR_TYPE_ORDER = "icon_tuner_cellular_type_order"
    const val KEY_ICON_CELLULAR_TYPE_SINGLE_SWAP = "icon_tuner_cellular_type_single_swap"
    const val KEY_ICON_CELLULAR_TYPE_CUSTOM = "icon_tuner_cellular_type_custom"
    const val KEY_ICON_CELLULAR_TYPE_CUSTOM_VAL = "icon_tuner_cellular_type_custom_val"
    const val KEY_ICON_TYPE_TYPOGRAPHY = "icon_tuner_type_typography"
    const val KEY_ICON_TYPE_SIZE_PERCENT = "icon_tuner_type_size_percent"
    const val KEY_ICON_TYPE_WEIGHT = "icon_tuner_type_weight"
    const val KEY_ICON_CELLULAR_TYPE_SMALL_5GA = "icon_tuner_cellular_type_small_5ga"
    const val KEY_ICON_DUO_TOP_PERCENT = "icon_duo_top_percent"
    const val KEY_ICON_DUO_CELLULAR_DOTS = "icon_duo_cellular_dots"
    const val KEY_ICON_DUO_DUAL_DOTS = "icon_duo_dual_dots"
    const val KEY_ICON_DUO_CLICK_EXPAND = "icon_duo_click_expand"
    const val KEY_ICON_DUO_ENABLED = "icon_duo_enabled"
    const val KEY_ICON_DUO_EXPANDED = "icon_duo_expanded"
    /** Expanded cellular bars, independent of the expanded battery choice: 0 native, 1 stacked. */
    const val KEY_ICON_DUO_EXPANDED_SIGNAL_STYLE = "icon_duo_expanded_signal_style"
    /** Duo glyph height in dp, clamped by `DuoLayout` to its own range. */
    const val KEY_ICON_DUO_SIZE = "icon_duo_size"
    /** Space before the Duo icon in dp, clamped by `DuoLayout`; negative pulls neighbours closer. */
    const val KEY_ICON_DUO_MARGIN_START = "icon_duo_margin_start_dp"
    const val KEY_ICON_DUO_RING_SCALE = "icon_duo_ring_scale"
    const val KEY_ICON_DUO_WIFI_SCALE = "icon_duo_wifi_scale"
    const val KEY_ICON_DUO_CELLULAR_SCALE = "icon_duo_cellular_scale"
    const val KEY_ICON_DUO_TYPE_SCALE = "icon_duo_type_scale"
    const val KEY_ICON_DUO_DOTS_SCALE = "icon_duo_dots_scale"
    const val KEY_ICON_DUO_AIRPLANE_SCALE = "icon_duo_airplane_scale"
    const val KEY_ICON_DUO_BATTERY_SCALE = "icon_duo_battery_scale"
    const val KEY_ICON_DUO_PERCENT_SCALE = "icon_duo_percent_scale"
    // Stacked mobile signal, rebuilt on Flux Decor 2.0.3's view-level model. The SVG keys match
    // Hyper Helper's t32.f-o: single/stacked styles are independent because their source documents
    // have different id matrices; style 2 means the validated imported SVG for that side.
    const val KEY_ICON_STACKED_SIGNAL_STYLE = "icon_stacked_signal_style"
    /** 0: the host's standalone label beside the bars; 1: each SIM's label drawn at its own row. */
    const val KEY_ICON_STACKED_TYPE_LABEL_STYLE = "icon_stacked_type_label_style"
    /** dp added to every artwork's gap between bars ([StackedSpacing.BAR_GAP_RANGE_DP]). */
    const val KEY_ICON_STACKED_BAR_GAP = "icon_stacked_bar_gap_dp"
    /** Per-row label to bars gap in dp ([StackedSpacing.TYPE_GAP_RANGE_DP]). */
    const val KEY_ICON_STACKED_TYPE_GAP = "icon_stacked_type_gap_dp"
    const val KEY_ICON_STACKED_SIZE = "icon_stacked_size_percent"
    const val KEY_ICON_STACKED_MARGIN_START = "icon_stacked_margin_start_dp"
    const val KEY_ICON_STACKED_MARGIN_END = "icon_stacked_margin_end_dp"
    const val KEY_ICON_STACKED_VERTICAL_OFFSET = "icon_stacked_vertical_offset_dp"
    const val KEY_ICON_TYPE_MARGIN_START = "icon_cellular_type_margin_start_dp"
    const val KEY_ICON_TYPE_MARGIN_END = "icon_cellular_type_margin_end_dp"
    const val KEY_ICON_STACKED_ENABLED = "icon_stacked_enabled"
    const val KEY_ICON_STACKED_WEIGHT = "icon_tuner_stacked_weight"
    const val KEY_ICON_STACKED_ALPHA_FG = "icon_tuner_stacked_icon_alpha_fg"
    const val KEY_ICON_STACKED_ALPHA_BG = "icon_tuner_stacked_icon_alpha_bg"
    const val KEY_ICON_STACKED_ALPHA_ERROR = "icon_tuner_stacked_icon_alpha_error"
    const val KEY_ICON_STACKED_PADDING_START = "icon_tuner_stacked_icon_padding_start"
    const val KEY_ICON_STACKED_PADDING_END = "icon_tuner_stacked_icon_padding_end"
    const val KEY_ICON_STACKED_TYPE_HIDE_DISCONNECT = "icon_tuner_stacked_type_hide_disconnect"
    const val KEY_ICON_STACKED_TYPE_HIDE_WIFI = "icon_tuner_stacked_type_hide_wifi"
    const val KEY_ICON_CELLULAR_TYPE_KEEP_ON_WIFI = "icon_tuner_cellular_type_keep_on_wifi"
    const val KEY_ICON_STACKED_TYPE_ROAMING = "stacked_s_type_roaming"
    const val KEY_ICON_STACKED_TYPE_SIZE = "icon_tuner_stacked_type_size_val"
    const val KEY_ICON_STACKED_TYPE_WEIGHT = "stacked_s_type_weight_val"
    const val KEY_ICON_STACKED_TYPE_SINGLE_WEIGHT = "sb_font_stacked_type_single_weight"
    const val KEY_ICON_STACKED_TYPE_WIDTH_CONDENSED = "sb_font_stacked_type_width_condensed"
    const val KEY_ICON_STACKED_TYPE_PADDING_START = "icon_tuner_stacked_type_padding_left_val"
    const val KEY_ICON_STACKED_TYPE_PADDING_END = "icon_tuner_stacked_type_padding_right_val"
    const val KEY_ICON_STACKED_TYPE_VERTICAL_OFFSET = "icon_tuner_stacked_type_v_offset"
    const val KEY_ICON_STACKED_TYPE_FONT = "sb_font_stacked_type_font"
    const val KEY_ICON_WIFI_STANDARD_MODE = "icon_tuner_wifi_standard_mode"
    const val KEY_ICON_WIFI_STANDARD_MAP = "icon_tuner_wifi_standard_map"
    const val KEY_ICON_WIFI_PADDING = "icon_tuner_wifi_padding"
    const val KEY_ICON_WIFI_PADDING_START_VAL = "icon_tuner_wifi_padding_start_val"
    const val KEY_ICON_WIFI_PADDING_END_VAL = "icon_tuner_wifi_padding_end_val"
    const val KEY_ICON_LEFT_CONTAINER_ENABLED = "icon_left_container_enabled"
    const val KEY_ICON_LEFT_ZEN = "icon_left_zen"
    const val KEY_ICON_LEFT_VOLUME = "icon_left_volume"
    const val KEY_ICON_LEFT_HOTSPOT = "icon_left_hotspot"
    const val KEY_ICON_LEFT_ALARM_CLOCK = "icon_left_alarm_clock"
    const val KEY_ICON_LEFT_LOCATION = "icon_left_location"
    const val KEY_ICON_LEFT_BLUETOOTH = "icon_left_bluetooth"
    const val KEY_ICON_LEFT_NFC = "icon_left_nfc"
    const val KEY_ICON_LEFT_VPN = "icon_left_vpn"
    const val KEY_ICON_MIRROR_AIRPLANE = "icon_mirror_airplane"
    /** How the icons reach the control center: 0 module overlays follow the drag, 1 host crossfade. */
    const val KEY_ICON_PANEL_TRANSITION = "icon_panel_transition"
    const val PANEL_TRANSITION_FADE = 1
    const val KEY_ICON_LEFT_AIRPLANE = "icon_left_airplane"
    // The host carrier "airplane mode" label per header; values are `AirplaneLabelMode.storedValue`.
    const val KEY_ICON_AIRPLANE_LABEL_CONTROL_CENTER = "icon_airplane_label_control_center"
    const val KEY_ICON_AIRPLANE_LABEL_NOTIFICATION = "icon_airplane_label_notification"
    const val KEY_ICON_AIRPLANE_LABEL_KEYGUARD = "icon_airplane_label_keyguard"
    const val KEY_ICON_LEFT_NETWORK_SPEED = "icon_left_network_speed"
    const val KEY_ICON_LEFT_HEADSET = "icon_left_headset"
    const val KEY_ICON_LEFT_ROTATION_LOCK = "icon_left_rotation_lock"
    // Carrier label hiding, ported from Hyper Helper's `HideCarrierLabel` (keys match upstream
    // w22.* / x22.e-f). `KEY_ICON_HIDE_CARRIER_*` cover the status-bar / control-center carrier
    // rows and the HD icon; `KEY_ICON_HIDE_LS_CARRIER_*` cover the lockscreen header.
    const val KEY_ICON_HIDE_CARRIER_ONE = "statusbar_hide_carrier_one"
    const val KEY_ICON_HIDE_CARRIER_TWO = "statusbar_hide_carrier_two"
    // Retain the dropdown storage key from the earlier name-only implementation.
    const val KEY_ICON_CC_CARRIER_HIDING = "icon_cc_carrier_name_hiding"
    const val KEY_ICON_HIDE_CARRIER_HD = "statusbar_hide_carrier_hd"
    const val KEY_ICON_HIDE_LS_CARRIER_ONE = "systemui_ls_hide_carrier_one"
    const val KEY_ICON_HIDE_LS_CARRIER_TWO = "systemui_ls_hide_carrier_two"
    // Status-bar connection speed; stored indexes follow the enums in `NetworkSpeedOptions`.
    const val KEY_ICON_NET_SPEED_LAYOUT = "icon_net_speed_layout"
    const val KEY_ICON_NET_SPEED_CONTENT = "icon_net_speed_content"
    /** Single- and two-row text size. */
    const val KEY_ICON_NET_SPEED_TEXT_SIZE = "icon_net_speed_text_size_percent"
    /** Two-row distance between the rows. */
    const val KEY_ICON_NET_SPEED_ROW_SPACING = "icon_net_speed_row_spacing_percent"
    /** Single- and two-row font weight as a `wght` axis value. */
    const val KEY_ICON_NET_SPEED_WEIGHT = "icon_net_speed_weight"
    const val KEY_ICON_NET_SPEED_ARROW = "icon_net_speed_arrow"
    const val KEY_ICON_NET_SPEED_PRECISION = "icon_net_speed_precision"
    const val KEY_ICON_NET_SPEED_UNIT = "icon_net_speed_unit"
    const val KEY_ICON_NET_SPEED_HIDE_SLOW = "icon_net_speed_hide_slow"
    const val KEY_ICON_NET_SPEED_SLOW_THRESHOLD = "icon_net_speed_slow_threshold_kb"
    /** Seconds between samples; 0 keeps the host's 4 s. */
    const val KEY_ICON_NET_SPEED_INTERVAL = "icon_net_speed_interval"
    const val KEY_ICON_MOBILE_ROW_STYLE = "icon_tuner_mobile_row_style"
    const val KEY_ICON_EXT_BLOCKED = "icon_ext_blocked"
    // Ignore the system's own icon hiding.
    const val KEY_ICON_IGNORE_SYS_HIDE = "icon_ignore_sys_hide"
    // Retired boolean toggle; migrated to KEY_ICON_PRIVACY_INDICATOR_MODE.
    const val KEY_ICON_HIDE_PRIVACY = "icon_hide_privacy"
    const val KEY_ICON_PRIVACY_INDICATOR_MODE = "icon_privacy_indicator_mode"
    const val KEY_ICON_PRIVACY_EXCLUDED_APPS = "icon_privacy_excluded_apps"
}
