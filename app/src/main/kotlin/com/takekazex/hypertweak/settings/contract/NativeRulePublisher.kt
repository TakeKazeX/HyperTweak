package com.takekazex.hypertweak.settings.contract

import android.content.Context

/**
 * Native payload queries for the app UI. Settings themselves reach the launcher payload only
 * through Preferences and SystemUI's carrier broadcast.
 */
internal interface NativeRulePublisher {
    suspend fun desktopGridStatus(context: Context): DesktopGridStatus? = null
}
