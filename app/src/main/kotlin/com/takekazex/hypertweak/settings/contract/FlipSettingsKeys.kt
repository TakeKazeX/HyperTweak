package com.takekazex.hypertweak.settings.contract

/** Settings of the flip-phone (MIX Flip) outer screen. */
object FlipSettingsKeys {
    /** The outer-screen launcher; its presence is what marks a device as a flip phone. */
    const val PACKAGE = "com.miui.fliphome"

    /** Every launchable app may be added to and opened on the outer screen. Default off. */
    const val KEY_OUTER_SCREEN_ALL_APPS = "flip_outer_screen_all_apps"
}
