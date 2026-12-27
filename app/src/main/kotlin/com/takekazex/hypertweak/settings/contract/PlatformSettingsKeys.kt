package com.takekazex.hypertweak.settings.contract

/** Persisted contract; values remain independent of storage and host implementations. */
object PlatformSettingsKeys {
    const val KEY_FORCE_GROUP_EXEMPT_APPS = "system_force_group_exempt_apps"
    const val KEY_HTML_VIEWER_MILLET = "html_viewer_millet"
    const val KEY_AIVS_REDIRECT = "aivs_redirect"
    const val KEY_NATIVE_PAD_DOCK = "launcher_native_pad_dock"
    /** Shows the small-window action in the launcher icon shortcut menu (native rule). */
    const val KEY_LAUNCHER_SMALL_WINDOW_MENU = "launcher_small_window_menu"
    /** Shows the share-app action in the launcher icon shortcut menu (native rule + system_server route). */
    const val KEY_LAUNCHER_SHARE_APP_MENU = "launcher_share_app_menu"
    const val KEY_LAUNCHER_SHORTCUT_MANAGEMENT = "launcher_shortcut_management"
    const val KEY_LAUNCHER_TITLES = "launcher_titles"
    /** Lets a swipe past the last desktop page scroll back to the first page (native rule). */
    const val KEY_LAUNCHER_WORKSPACE_LOOP = "launcher_workspace_loop"
    /** Centers the recents card header's icon and title (native rule). */
    const val KEY_LAUNCHER_RECENTS_HEADER_CENTER = "launcher_recents_header_center"
    /** Hides the app icon in the recents card header (native rule). */
    const val KEY_LAUNCHER_RECENTS_HEADER_HIDE_ICON = "launcher_recents_header_hide_icon"
    /** Hides the app name in the recents card header (native rule). */
    const val KEY_LAUNCHER_RECENTS_HEADER_HIDE_TITLE = "launcher_recents_header_hide_title"
    /** Notification badges take the app icon's colour (native rule, colours sampled in SystemUI). */
    const val KEY_LAUNCHER_BADGE_ICON_COLOR = "launcher_badge_icon_color"
    /** Launching an app from an open folder closes the folder (native rule, the host's laptop-mode close). */
    const val KEY_BOTTOM_CORNER_ACTIONS = "launcher_bottom_corner_actions"
    const val KEY_BOTTOM_CORNER_LEFT_ACTION = "bottom_corner_left_action"
    const val KEY_BOTTOM_CORNER_RIGHT_ACTION = "bottom_corner_right_action"
    const val KEY_LAUNCHER_CLOCK_WIDGET = "launcher_clock_widget"
    const val KEY_LAUNCHER_FOLDER_LAUNCH_CLOSE = "launcher_folder_launch_close"
    /** Hides the status bar while the launcher Recents page is shown (SystemUI visual fade). */
    const val KEY_LAUNCHER_RECENTS_HIDE_STATUS_BAR = "launcher_recents_hide_status_bar"
    /** Packed [LauncherLayoutMargins]: workspace top and Dock/search bottom offsets (native rule). */
    const val KEY_LAUNCHER_LAYOUT_MARGINS = "launcher_layout_margins"
    /** Packed [NativeDockGlassGeometry]. */
    const val KEY_NATIVE_DOCK_GLASS = "launcher_native_dock_glass"
    const val KEY_NATIVE_RULE_REVISION = "native_rules_revision"
    const val KEY_REMOVE_GMS_RESTRICTION = "remove_gms_restriction"
    const val KEY_BLOCK_DOWNLOAD_XL_LOG_DIR = "block_download_xl_log_dir"
    const val KEY_DOWNLOAD_ALWAYS_SHOW_FULL_LINK = "download_always_show_full_link"
    const val KEY_DOWNLOAD_HIDE_XL = "download_hide_xl"
    const val KEY_DOWNLOAD_ADD_NEW_BUTTON = "download_add_new_button"
    /** Per-task Download Manager Super Island focus notifications. */
    const val KEY_DOWNLOAD_FOCUS_NOTIFICATION = "download_focus_notification"
    const val KEY_FULL_SCREEN_TRANSLATE = "circle_to_search_full_screen_translate"
    const val KEY_ASK_ABOUT_SCREEN = "circle_to_search_ask_about_screen"
    const val LOCKSCREEN_FINGERPRINT_AVOID_DEFAULT = 0
    const val LOCKSCREEN_FINGERPRINT_AVOID_NO = 1
    const val LOCKSCREEN_FINGERPRINT_AVOID_ALWAYS = 2
    const val KEY_HIDE_GESTURE_BAR = "hide_gesture_bar"
    const val KEY_HIDE_GESTURE_BAR_RECENTS = "hide_gesture_bar_recents"
    const val KEY_HIDE_GESTURE_BAR_LAUNCHER = "hide_gesture_bar_launcher"
    const val KEY_POWER_BUTTON_ACTION = "power_button_long_press_action"
    const val POWER_BUTTON_ACTION_DISABLED = 0
    const val POWER_BUTTON_ACTION_CIRCLE_TO_SEARCH = 1
    const val POWER_BUTTON_ACTION_DEFAULT_ASSISTANT = 2
    const val POWER_BUTTON_ACTION_GOOGLE_LENS = 3
    const val KEY_POWER_BUTTON_CTS = "power_button_circle_to_search"
    const val KEY_SHOW_IN_SETTINGS = "show_in_settings"
    const val KEY_SHOW_IN_SETTINGS_POSITION = "show_in_settings_position"
    const val SHOW_IN_SETTINGS_POSITION_TOP = 0
    const val SHOW_IN_SETTINGS_POSITION_BOTTOM = 1
    const val KEY_SHOW_GOOGLE_SERVICES_IN_SETTINGS = "show_google_services_in_settings"
    const val KEY_SETTINGS_GLOBAL_INTERFACE = "settings_global_interface"
    const val KEY_SETTINGS_ONDEVICE_MODEL_ENTRY = "settings_ondevice_model_entry"
    const val KEY_SETTINGS_GEMINI_ENTRY = "settings_gemini_entry"
    // Verified mirrors of device-persistent vendor properties; never replayed at boot or upgrade.
    const val KEY_WIFI_CNSS_DIAG_ENABLED = "wifi_cnss_diag_enabled"
    const val KEY_WIFI_TCPDUMP_ENABLED = "wifi_tcpdump_enabled"
    const val KEY_WIFI_DETAIL_IP_MULTILINE = "wifi_detail_ip_multiline"
    const val KEY_WIFI_SAVED_NETWORKS_ENTRY_POSITION = "wifi_saved_networks_entry_position"
    const val KEY_WIFI_SAVED_NETWORK_CUSTOM_ACTIONS = "wifi_saved_network_custom_actions"
    const val WIFI_SAVED_NETWORKS_POSITION_DEFAULT = 0
    const val WIFI_SAVED_NETWORKS_POSITION_BELOW_ACCELERATION = 1
    const val WIFI_SAVED_NETWORKS_POSITION_ABOVE_ADVANCED = 2
    const val KEY_SYSTEM_HELPER_DISABLED = "system_helper_disabled"
    const val KEY_SYSTEM_HELPER_MANAGED = "system_helper_managed"
    const val KEY_DISABLE_VIDEO_RINGBACK = "disable_video_ringback"
    const val KEY_ENABLE_NETWORK_TYPE_MENU = "enable_network_type_menu"
    const val KEY_LINK_TURBO_ALL_APPS = "link_turbo_all_apps"
    const val KEY_ALLOW_NEVER_SCREEN_TIMEOUT = "allow_never_screen_timeout"
    const val KEY_LBE_CLIPBOARD_TOAST = "lbe_clipboard_toast"
    const val KEY_AICR_COPY_DIRECT_DEFAULT_BROWSER = "aicr_copy_direct_default_browser"
    const val KEY_MISHARE_DEFAULT_BROWSER = "mishare_default_browser"
    const val KEY_TAPLUS_DEFAULT_BROWSER = "taplus_default_browser"
    const val KEY_XIAOAI_SCREEN_DEFAULT_BROWSER = "xiaoai_screen_default_browser"
    const val KEY_XIAOAI_RECOMMEND_DEFAULT_BROWSER = "xiaoai_recommend_default_browser"
    const val KEY_ROUTER_ADMIN_DEFAULT_BROWSER = "router_admin_default_browser"
    const val KEY_QSB_DEFAULT_BROWSER = "qsb_default_browser"
    const val KEY_QSB_EXTRA_ENGINES = "qsb_extra_engines"
    const val KEY_QSB_BLOCK_ENGINE_REFRESH = "qsb_block_engine_refresh"
    const val KEY_MITRUST_DISABLE_RISK_MONITORING = "mitrust_disable_risk_monitoring"
    const val KEY_GUARD_PROVIDER_DISABLE_ENVIRONMENT_CHECK = "guard_provider_disable_environment_check"
    const val KEY_SECURITY_CENTER_DOCK_UNLIMITED_PINNED = "securitycenter_dock_unlimited_pinned"
    const val KEY_SECURITY_CENTER_DOCK_UNLIMITED_PREDICTIONS = "securitycenter_dock_unlimited_predictions"
    const val KEY_SECURITY_CENTER_DOCK_APP_SHORTCUTS = "securitycenter_dock_app_shortcuts"
    const val KEY_SECURITY_CENTER_DOCK_APP_SHORTCUTS_FREEFORM = "securitycenter_dock_app_shortcuts_freeform"
    const val KEY_SECURITY_CENTER_FORCE_UNLOCK_GUNSIGHT = "securitycenter_force_unlock_gunsight"
    const val KEY_SECURITY_CENTER_FORCE_UNLOCK_MACRO = "securitycenter_force_unlock_macro"
    const val KEY_SECURITY_CENTER_SIDEBAR_MODE = "securitycenter_sidebar_mode"
    const val KEY_SECURITY_CENTER_HIDE_DOLBY_POPUP = "securitycenter_hide_dolby_popup"
    const val KEY_SECURITY_CENTER_HIDE_GAME_POPUP = "securitycenter_hide_game_popup"
    const val KEY_SECURITY_CENTER_DOCK_PREDICT_LIMIT = "securitycenter_dock_predict_limit"
    const val KEY_SECURITY_CENTER_SKIP_LOCAL_SU_CHECK = "securitycenter_skip_local_su_check"
    const val KEY_SECURITY_CENTER_DISABLE_SAFEPAY_AUTO_SCAN = "securitycenter_disable_safepay_auto_scan"
    const val KEY_SECURITY_CENTER_DISABLE_ROOT_SCAN_ITEM = "securitycenter_disable_root_scan_item"
    const val KEY_SECURITY_CENTER_DISABLE_USB_INSTALL_INTERCEPT = "securitycenter_disable_usb_install_intercept"
    const val KEY_SECURITY_CENTER_BYPASS_USB_INSTALL_NETWORK_VERIFY = "securitycenter_bypass_usb_install_network_verify"
    const val KEY_NETWORK_ASSISTANT_IGNORE_OFFLINE = "network_assistant_ignore_offline"
    const val KEY_BARRAGE_ANY_APP = "barrage_any_app"
    const val KEY_CONTACTS_BUSINESS_HALL_IGNORE_OFFLINE = "contacts_business_hall_ignore_offline"
    const val KEY_CONTACTS_BUSINESS_HALL_AD_BLOCK = "contacts_business_hall_ad_block"
    const val KEY_SHARE_PANEL_SHOW_ALL = "share_panel_show_all"
    /** [ShareMenuLists] lists for the share menu (ChooserActivity) and Open with (ResolverActivity). */
    const val KEY_SHARE_MENU_HIDDEN = "share_menu_hidden"
    const val KEY_SHARE_MENU_PINNED = "share_menu_pinned"
    const val KEY_OPEN_WITH_HIDDEN = "open_with_hidden"
    const val KEY_OPEN_WITH_PINNED = "open_with_pinned"
    const val KEY_OPEN_WITH_HIDE_RECOMMEND = "open_with_hide_recommend"
    const val KEY_GUARD_PROVIDER_BLOCK_UPLOAD_APP_LIST = "guard_provider_block_upload_app_list"
    const val KEY_MILINK_BLOCK_HPPLAY_FILES = "milink_block_hpplay_files"
    /** MiLink sub-screen allow list plus Mirror's relay allow list (needs the `com.xiaomi.mirror` scope). */
    const val KEY_MILINK_UNLOCK_SEND_APP = "milink_unlock_send_app"
    const val KEY_MILINK_IGNORE_CLIPBOARD_REGION = "milink_ignore_clipboard_region"
    const val KEY_MILINK_CAST_FIT_SCREEN = "milink_cast_fit_screen"
    const val KEY_ALLOW_THIRD_PARTY_THEME = "allow_third_party_theme"
    const val KEY_USE_FLOATING_BOTTOM_BAR = "use_floating_bottom_bar"
    const val KEY_FLOATING_BAR_STYLE = "floating_bar_style"
    const val KEY_PREDICTIVE_BACK_STYLE = "predictive_back_style"
    const val KEY_PREDICTIVE_BACK_FOLLOW_GESTURE = "predictive_back_follow_gesture"
    const val KEY_ALLOW_LANDSCAPE = "allow_landscape"
    const val KEY_UNLOCK_PASSKEY = "unlock_passkey"
    const val KEY_UNLOCK_THIRD_PARTY_DARK_MODE = "unlock_third_party_dark_mode"
    const val KEY_DARK_MODE_IMMEDIATE_SCHEDULE = "dark_mode_immediate_schedule"
    const val KEY_NATIVE_PICKER = "native_picker"
    const val KEY_NATIVE_PHOTO_PICKER = "native_photo_picker"
    const val KEY_NATIVE_FILE_PICKER = "native_file_picker"
    const val KEY_AOSP_PACKAGE_INSTALLER = "aosp_package_installer"
    const val KEY_AOSP_POWER_MENU = "aosp_power_menu"
    const val KEY_AOSP_VOLUME_PANEL = "aosp_volume_panel"
    const val KEY_AOSP_VOLUME_HAPTIC_MIUI = "aosp_volume_haptic_miui"
    const val KEY_FORCE_SCREENSHOT = "system_force_screenshot"
    const val KEY_VOLUME_KEY_STEP_ENABLED = "volume_key_step_enabled"
    const val KEY_VOLUME_KEY_STEP_COUNT = "volume_key_step_count"
    const val KEY_VOLUME_KEY_STEP_SCOPE = "volume_key_step_scope"
    const val KEY_VOLUME_FIRST_PRESS = "volume_first_press"
    const val DEFAULT_VOLUME_KEY_STEP_COUNT = 15
    const val VOLUME_KEY_SCOPE_MEDIA_ONLY = 0
    const val VOLUME_KEY_SCOPE_ACTIVE_STREAM = 1
    const val KEY_EXTEND_UNLOCK_FIX = "extend_unlock_fix"
    const val KEY_AOSP_CLIPBOARD_EDITOR = "aosp_clipboard_editor"
    const val KEY_AOSP_APP_INFO_ENTRY = "aosp_app_info_entry"
    const val KEY_AOSP_APP_MANAGER_ENTRY = "aosp_app_manager_entry"
    const val KEY_SECURITY_CENTER_BUBBLE_NOTIFICATION_UNLOCK = "securitycenter_bubble_notification_unlock"
    const val KEY_SECURITY_CENTER_HIDE_LOW_BATTERY_WARNING = "securitycenter_hide_low_battery_warning"
    const val KEY_SECURITY_CENTER_LOW_BATTERY_MODE = "securitycenter_low_battery_mode"
    const val SECURITY_CENTER_LOW_BATTERY_FOLLOW = 0
    const val SECURITY_CENTER_LOW_BATTERY_HIDE_DIALOG = 1
    const val SECURITY_CENTER_LOW_BATTERY_SILENT = 2
    const val KEY_SECURITY_CENTER_PERMISSION_WARNING_MODE = "securitycenter_permission_warning_mode"
    const val SECURITY_CENTER_WARNING_FOLLOW_SYSTEM = 0
    const val SECURITY_CENTER_WARNING_SKIP_COUNTDOWN = 1
    const val SECURITY_CENTER_WARNING_DIRECT_APPROVE = 2
    const val KEY_SECURITY_CENTER_SHOW_DETAILED_POWER_DATA = "securitycenter_show_detailed_power_data"
    const val KEY_SECURITY_CENTER_RESTORE_POWER_RANKING = "securitycenter_restore_power_ranking"
    const val KEY_SECURITY_CENTER_SHOW_BERSERK_MODE = "securitycenter_show_berserk_mode"
    const val KEY_SECURITY_CENTER_MORE_BATTERY_INFO = "securitycenter_more_battery_info"
    const val KEY_SECURITY_CENTER_BATTERY_HEALTH_ALGORITHM = "securitycenter_battery_health_algorithm"
    const val SECURITY_CENTER_BATTERY_HEALTH_OFFICIAL = 0
    const val SECURITY_CENTER_BATTERY_HEALTH_RAW_SOH = 1
    const val SECURITY_CENTER_BATTERY_HEALTH_CHARGE_FULL = 2
    const val SECURITY_CENTER_BATTERY_HEALTH_FCC = 3
    const val KEY_SECURITY_CENTER_PRIVACY_CALL_ENTRY = "securitycenter_privacy_call_entry"
    const val KEY_SECURITY_CENTER_ANTI_PEEPING_MODE = "securitycenter_anti_peeping_mode"
    const val SECURITY_CENTER_ANTI_PEEPING_SYSTEM_DEFAULT = 0
    const val SECURITY_CENTER_ANTI_PEEPING_V1 = 1
    const val SECURITY_CENTER_ANTI_PEEPING_V2 = 2
    const val KEY_SECURITY_CENTER_FRONT_CAMERA_ASSISTANT_ENTRY = "securitycenter_front_camera_assistant_entry"
    const val KEY_SECURITY_CENTER_CALL_PRIVACY_CAMERA_ENTRY = "securitycenter_call_privacy_camera_entry"
    const val KEY_SECURITY_CENTER_APP_LOCK_SCRAMBLE_PIN = "securitycenter_app_lock_scramble_pin"
    const val KEY_AOSP_IME_ENABLED = "aosp_ime_fullscreen"
    const val KEY_AOSP_IME_PACKAGES = "aosp_ime_packages"
    const val KEY_AOSP_IME_NAV_BAR_START = "aosp_ime_nav_bar_start"
    const val KEY_AOSP_IME_NAV_BAR_END = "aosp_ime_nav_bar_end"
    const val KEY_AOSP_IME_MIUI_IME_LIST = "aosp_ime_miui_ime_list"
    const val KEY_AOSP_IME_FORCE_ALL = "aosp_ime_force_all"
    const val KEY_AOSP_IME_RAISE_STYLE = "aosp_ime_raise_style"
    const val KEY_DISABLE_SPATIAL_AUDIO = "disable_spatial_audio"
    const val KEY_FORCE_ADAPTIVE_ANC = "force_adaptive_anc"
    const val KEY_FCM_LIVE_ENABLED = "fcm_live_enabled"
    const val KEY_POWERKEEPER_BLOCK_WHITELIST_RESTORE = "powerkeeper_block_whitelist_restore"
    const val KEY_FREEFORM_BLUR_TRANSITION = "freeform_blur_transition"
    const val KEY_MOTION_CUES_FREEFORM_FIX = "motion_cues_freeform_fix"
    const val KEY_REMOVE_ISLAND_PLACEHOLDER = "systemui_remove_island_placeholder"
    const val KEY_THREE_ISLANDS = "systemui_three_islands"
    const val KEY_LANDSCAPE_FULL_ISLANDS = "systemui_landscape_full_islands"
    const val KEY_LANDSCAPE_MORE_ISLANDS = "systemui_landscape_more_islands"
    const val KEY_ISLAND_NARROW_TIME_FONT = "systemui_island_narrow_time_font"
    const val KEY_ISLAND_LIVE_UPDATE_ICON = "systemui_island_live_update_icon"
    const val KEY_ISLAND_PULL_DOWN_STRETCH = "systemui_island_pull_down_stretch"
    const val KEY_ISLAND_LOTTIE_RESUME = "systemui_island_lottie_resume"
    const val KEY_ISLAND_FLASHLIGHT_CONTROL = "systemui_island_flashlight_control"
    const val KEY_FOCUS_NOTIFICATION_UNLOCK_WHITELIST = "focus_notification_unlock_whitelist"
    const val KEY_MEDIA_SUPER_ISLAND_MULTI_SESSION = "media_super_island_multi_session"
    const val KEY_MEDIA_SUPER_ISLAND_UNLOCK_WHITELIST = "media_super_island_unlock_whitelist"
    const val KEY_XMSF_UNLOCK_FOCUS_AUTH = "xmsf_unlock_focus_auth"
    const val KEY_IGNORED_SCOPE_PROMPTS = "ignored_scope_prompts"
    const val KEY_PA_MODEL_SPOOF = "pa_model_spoof"
    const val KEY_PA_MODEL_SPOOF_MODEL = "pa_model_spoof_model"
    const val KEY_PA_MODEL_SPOOF_DEVICE = "pa_model_spoof_device"
    const val DEFAULT_PA_MODEL_SPOOF_MODEL = "2203121C"
    const val DEFAULT_PA_MODEL_SPOOF_DEVICE = "thor"
    const val KEY_PENDING_RESTART_SCOPES = "pending_restart_scopes"
    const val KEY_RECORD_LOGS = "record_logs"
    // Force status-bar region sampling (light-bar samples the region behind the status bar so
    // icons/background adapt), ported from Hyper Helper's `RegionSampling` (key matches upstream
    // i32.c). Int-typed: 0 off, 1 on.
    const val KEY_STATUSBAR_REGION_SAMPLING = "statusbar_region_sampling"
    // Limit how many notification icons the status bar keeps (ported from Hyper Helper's u32.a/b;
    // the switch is off by default). The count is Int-typed: minimum 0 (keep no notification
    // icons), default 3, maximum 15 — see `NotificationIconLimit`, which the settings row and
    // `NotificationMaxNumberHooker` both use.
    const val KEY_STATUSBAR_NOTIFICATION_MAX = "statusbar_notif_max"
    const val KEY_STATUSBAR_NOTIFICATION_ICON_MAX = "statusbar_notif_icon_max"
    const val KEY_EDITOR_DEBLUR = "editor_deblur"
    const val KEY_EDITOR_IMAGE_VIDEO = "editor_image_video"
    const val KEY_EDITOR_ID_PHOTO = "editor_id_photo"
    const val KEY_EDITOR_AGENT = "editor_agent"
    const val KEY_EDITOR_COMPOSITION = "editor_composition"
    const val KEY_EDITOR_LEGEND = "editor_legend"
    const val KEY_EDITOR_FILTERS = "editor_filters"

    // Media-editor watermark unlock (com.miui.mediaeditor). See
    // `MediaEditorWatermarkHooker`; switches are read live, so only the first enable of
    // KEY_WM_UNLOCK_MASTER needs the editor process restarted (to install the hooks).
    const val KEY_WM_UNLOCK_MASTER = "wm_unlock_master"
    const val KEY_WM_LEICA = "wm_leica"
    const val KEY_WM_XIAOMI = "wm_xiaomi"
    const val KEY_WM_REDMI = "wm_redmi"
    const val KEY_WM_POCO = "wm_poco"
    const val KEY_WM_DISNEY1 = "wm_disney1"
    const val KEY_WM_DISNEY2 = "wm_disney2"
    const val KEY_WM_DISNEY3 = "wm_disney3"
    const val KEY_WM_VICTORIA = "wm_victoria"
    const val KEY_WM_LCC = "wm_lcc"
    const val KEY_WM_DOWNLOAD_ALL = "wm_download_all"
    const val KEY_WM_CAMERA = "wm_camera"
    const val KEY_UNLOCK_MORE_VISUAL_PERCEPTION = "unlock_more_visual_perception"
    const val KEY_UNLOCK_MORE_AON_GESTURES = "unlock_more_aon_gestures"
    const val KEY_UNLOCK_ADAPTIVE_REFRESH_PRO = "unlock_adaptive_refresh_pro"
    const val KEY_POWER_SAVE_OVERRIDE_MASTER = "power_save_override_master"
    const val KEY_KEEP_REFRESH_RATE_IN_POWER_SAVE = "keep_refresh_rate_in_power_save"
    const val KEY_KEEP_HAPTIC_FEEDBACK_IN_POWER_SAVE = "keep_haptic_feedback_in_power_save"
    const val KEY_KEEP_SYSTEM_SOUNDS_IN_POWER_SAVE = "keep_system_sounds_in_power_save"
    const val KEY_KEEP_WAKEUP_GESTURES_IN_POWER_SAVE = "keep_wakeup_gestures_in_power_save"
    const val KEY_BATTERY_AUTO_POWER_SAVE_ENABLED = "battery_auto_power_save_enabled"
    const val KEY_BATTERY_AUTO_POWER_SAVE_THRESHOLD = "battery_auto_power_save_threshold"
    const val KEY_EXIT_POWER_SAVE_WHEN_CHARGING = "exit_power_save_when_charging"
    const val DEFAULT_BATTERY_AUTO_POWER_SAVE_THRESHOLD = 20
    const val MIN_BATTERY_AUTO_POWER_SAVE_THRESHOLD = 10
    const val MAX_BATTERY_AUTO_POWER_SAVE_THRESHOLD = 50
    const val KEY_HIDE_RECENTS_CLEAR_BUTTON = "hide_recents_clear_button"
    const val KEY_XIAOAI_GESTURE_OPTIONS = "xiaoai_gesture_options"
    const val KEY_ANDROID_WIDGET_STACK = "android_widget_stack"
    const val KEY_FOLDER_STACK_PREVIEW = "folder_stack_preview"
    const val KEY_RECENTS_CARD_HAPTIC = "recents_card_haptic"
    const val KEY_OPENED_FOLDER_COLUMNS = "opened_folder_columns"
    const val DEFAULT_OPENED_FOLDER_COLUMNS = 3
    const val MIN_OPENED_FOLDER_COLUMNS = 3
    const val MAX_OPENED_FOLDER_COLUMNS = 5
    const val KEY_ALLOW_ANDROID_WIDGETS_TO_ASSISTANT = "allow_android_widgets_to_assistant"
    const val KEY_CONTEXTUAL_SEARCH_LONG_PRESS = "contextual_search_long_press"
    const val KEY_CONTEXTUAL_SEARCH_HAPTICS = "contextual_search_haptics"
}
