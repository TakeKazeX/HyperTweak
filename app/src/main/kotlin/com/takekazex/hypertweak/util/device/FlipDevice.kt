package com.takekazex.hypertweak.util.device

import android.content.Context
import android.content.pm.PackageManager
import com.takekazex.hypertweak.settings.contract.FlipSettingsKeys

/** A flip phone is a device that ships the outer-screen launcher; model names are not consulted. */
internal object FlipDevice {
    @Volatile private var cached: Boolean? = null

    fun isFlip(context: Context): Boolean = cached ?: try {
        context.packageManager.getApplicationInfo(FlipSettingsKeys.PACKAGE, PackageManager.MATCH_SYSTEM_ONLY)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }.also { cached = it }
}
