package com.takekazex.hypertweak.util.share

/**
 * The launcher's own "Share app" shortcut sends an implicit SEND with the APK MIME and the package
 * name in two extras, but no stream. system_server re-targets exactly that request to the module's
 * share page, which attaches the APK. Both sides use this contract.
 */
object LauncherApkShare {
    const val LAUNCHER_PACKAGE = "com.miui.home"
    const val MODULE_PACKAGE = "com.takekazex.hypertweak"
    const val ACTIVITY = "com.takekazex.hypertweak.ApkShareActivity"
    const val ACTION_SEND = "android.intent.action.SEND"
    const val APK_MIME = "application/vnd.android.package-archive"
    const val EXTRA_PACKAGE_NAME = "android.intent.extra.PACKAGE_NAME"
    const val EXTRA_MISHARE_PACKAGE_NAME = "com.miui.mishare.extra.MISHARE_APK_PACKAGE_NAME"
    const val EXTRA_STREAM = "android.intent.extra.STREAM"

    private val packageName = Regex("""[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+""")

    fun isPackageName(value: String?): Boolean = value != null && value.length <= 255 && packageName.matches(value)

    /**
     * The shared package of a launcher share request, or null for anything else. Explicit requests,
     * requests that already carry a stream or data, and mismatched package extras stay untouched.
     */
    fun requestedPackage(
        callingPackage: String?, action: String?, type: String?, explicit: Boolean, hasData: Boolean,
        hasStream: Boolean, packageExtra: String?, miSharePackageExtra: String?,
    ): String? {
        if (callingPackage != LAUNCHER_PACKAGE || action != ACTION_SEND || type != APK_MIME ||
            explicit || hasData || hasStream) return null
        if (packageExtra != miSharePackageExtra || !isPackageName(packageExtra)) return null
        return packageExtra
    }
}
