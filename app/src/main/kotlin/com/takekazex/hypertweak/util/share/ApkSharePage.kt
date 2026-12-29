package com.takekazex.hypertweak.util.share

import android.content.Intent

/** Opens the module's share page from a host process. */
object ApkSharePage {
    fun intent(packageName: String): Intent = Intent()
        .setClassName(LauncherApkShare.MODULE_PACKAGE, LauncherApkShare.ACTIVITY)
        .putExtra(LauncherApkShare.EXTRA_PACKAGE_NAME, packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or
            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
}
