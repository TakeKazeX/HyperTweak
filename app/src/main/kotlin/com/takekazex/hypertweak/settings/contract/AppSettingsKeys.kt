package com.takekazex.hypertweak.settings.contract

/** Persisted contract; values remain independent of storage and host implementations. */
object AppSettingsKeys {
    const val NAME = "hypertweak_settings"
    const val DEFAULT_SEED_COLOR = 0
    const val KEY_HIDE_LAUNCHER_ICON = "hide_launcher_icon"
    const val KEY_APP_BLUR_MODE = "app_blur_mode"
    /** 0 = off, 1 = uniform blur, 2 = progressive blur (default on OS4). */
    const val DEFAULT_APP_BLUR_MODE = 2
    const val DEFAULT_APP_BLUR_MODE_OS3 = 1
    fun defaultAppBlurMode(uiStyle: Int): Int =
        if (uiStyle == 1) DEFAULT_APP_BLUR_MODE else DEFAULT_APP_BLUR_MODE_OS3
    /** 0 = HyperOS 3 chrome, 1 = HyperOS 4 glass chrome. */
    const val KEY_APP_UI_STYLE = "app_ui_style"
    const val DEFAULT_APP_UI_STYLE = 1
    const val KEY_THEME_MODE = "theme_mode"
    const val KEY_USE_MONET = "theme_use_monet"
    const val KEY_SEED_COLOR = "theme_seed_color"
    const val KEY_THEME_PALETTE_STYLE = "theme_palette_style"
    const val KEY_PURE_BLACK_DARK_THEME = "pure_black_dark_theme"
    const val KEY_APP_DETAILS_ICON_LAUNCH = "app_details_icon_launch"
    const val KEY_APP_DETAILS_HIDE_REPORT = "app_details_hide_report"
    const val KEY_APP_DETAILS_ALLOW_DISABLE = "app_details_allow_disable"
    const val KEY_APP_DETAILS_MORE_INFO = "app_details_more_info"
    const val KEY_APP_LINK_MANAGEMENT = "app_link_management"
    const val KEY_APP_DETAILS_NAMED_SHARE = "app_details_named_share"
    const val KEY_APP_DETAILS_SHARE_ALL = "app_details_share_all"
    const val KEY_LANGUAGE = "app_language"
    const val KEY_PAGE_SCALE = "page_scale"
    const val KEY_APP_SHORTCUTS = "app_shortcuts"
    const val KEY_APP_SHORTCUTS_ORDER = "app_shortcuts_order"
    const val KEY_LOG_LEVEL = "debug_log_level"
    // Update system (module's own process only). Only user-visible settings live here, so they
    // travel with a settings backup. Everything transient (timestamps, the per-channel response
    // cache, skipped versions, the recovery arm and download sidecars) is kept in the separate
    // app-local `hypertweak_update` file by `util/update/UpdateStateStore`.
    const val KEY_UPDATE_CHANNEL = "update_channel"
    const val KEY_UPDATE_CHECK_INTERVAL = "update_check_interval"
    const val KEY_UPDATE_PROXY_MODE = "update_proxy_mode"
    /** User-supplied `https://` proxy base; blank means "use the built-in preset". */
    const val KEY_UPDATE_PROXY_URL = "update_proxy_url"
}
