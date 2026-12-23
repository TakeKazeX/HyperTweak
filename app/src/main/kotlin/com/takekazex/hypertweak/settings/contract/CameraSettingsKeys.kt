package com.takekazex.hypertweak.settings.contract

/** Persisted contract; values remain independent of storage and host implementations. */
object CameraSettingsKeys {
    const val KEY_CAMERA_IGNORE_DEVICE_MISMATCH = "camera_ignore_device_mismatch"
    const val KEY_CAMERA_IMPERSONATE_THEME_LCC = "camera_impersonate_theme_lcc"
    const val KEY_CAMERA_LEICA_STYLE = "camera_impersonate_leica_style"
    const val KEY_CAMERA_ALL_SHUTTER_SOUNDS = "camera_all_shutter_sounds"
    const val KEY_CAMERA_MASTERLIVE_TELE_FALLBACK = "camera_masterlive_tele_fallback"
    const val KEY_CAMERA_MASTERLIVE_VIDEO_SIZE_PROBE = "camera_masterlive_video_size_probe"
    const val KEY_CAMERA_MASTERLIVE_RED_CARPET = "camera_masterlive_red_carpet"
    const val KEY_CAMERA_MASTERLIVE_FULL_FOCAL = "camera_masterlive_full_focal"
    const val KEY_CAMERA_WM_CUSTOM = "camera_wm_custom"
    const val KEY_CAMERA_WM_CUSTOM_BRAND = "camera_wm_custom_brand"
    const val KEY_CAMERA_WM_CUSTOM_MODEL = "camera_wm_custom_model"
    const val KEY_CAMERA_ULTRA_HD_QUALITY = "camera_ultra_hd_quality"
    const val KEY_CAMERA_SELFIE_SETTINGS = "camera_selfie_settings"
    const val KEY_CAMERA_LEGENDARY_MOMENT_MODE = "camera_legendary_moment_mode"
    const val KEY_CAMERA_LEGENDARY_EXTRA_MODES = "camera_legendary_extra_modes"
    const val KEY_CAMERA_LEGENDARY_MOMENT = "camera_legendary_moment"
    const val KEY_CAMERA_SMART_COMPOSITION = "camera_smart_composition"
    const val KEY_CAMERA_CONTENT_CREDENTIAL = "camera_content_credential"
    const val KEY_CAMERA_ADAPTIVE_LENS = "camera_adaptive_lens"
    const val KEY_CAMERA_MASTERLIVE_ENABLE = "camera_masterlive_enable"
    const val KEY_CAMERA_FILTER_COLOR_PAD = "camera_filter_color_pad"
    const val KEY_CAMERA_WIDE_DEPTH_EXPAND = "camera_wide_depth_expand"
    const val KEY_CAMERA_VIDEO_SCENE_SUGGESTION = "camera_video_scene_suggestion"
    val booleanKeys = setOf(
        KEY_CAMERA_IGNORE_DEVICE_MISMATCH, KEY_CAMERA_IMPERSONATE_THEME_LCC,
        KEY_CAMERA_LEICA_STYLE, KEY_CAMERA_ALL_SHUTTER_SOUNDS,
        KEY_CAMERA_MASTERLIVE_TELE_FALLBACK, KEY_CAMERA_MASTERLIVE_VIDEO_SIZE_PROBE,
        KEY_CAMERA_MASTERLIVE_RED_CARPET, KEY_CAMERA_MASTERLIVE_FULL_FOCAL,
        KEY_CAMERA_WM_CUSTOM, KEY_CAMERA_ULTRA_HD_QUALITY, KEY_CAMERA_SELFIE_SETTINGS,
        KEY_CAMERA_LEGENDARY_EXTRA_MODES, KEY_CAMERA_LEGENDARY_MOMENT,
        KEY_CAMERA_SMART_COMPOSITION, KEY_CAMERA_CONTENT_CREDENTIAL,
        KEY_CAMERA_ADAPTIVE_LENS, KEY_CAMERA_MASTERLIVE_ENABLE,
        KEY_CAMERA_FILTER_COLOR_PAD,
        KEY_CAMERA_WIDE_DEPTH_EXPAND, KEY_CAMERA_VIDEO_SCENE_SUGGESTION
    )
    val stringKeys = setOf(KEY_CAMERA_WM_CUSTOM_BRAND, KEY_CAMERA_WM_CUSTOM_MODEL,
        KEY_CAMERA_LEGENDARY_MOMENT_MODE)
    val keys = booleanKeys + stringKeys
}
