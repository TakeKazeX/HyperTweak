package com.takekazex.hypertweak.util.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LauncherApkShareTest {
    private fun request(
        caller: String? = LauncherApkShare.LAUNCHER_PACKAGE, action: String? = LauncherApkShare.ACTION_SEND,
        type: String? = LauncherApkShare.APK_MIME, explicit: Boolean = false, data: Boolean = false,
        stream: Boolean = false, pkg: String? = "com.example.app", mishare: String? = pkg,
    ) = LauncherApkShare.requestedPackage(caller, action, type, explicit, data, stream, pkg, mishare)

    @Test fun routesOnlyTheLaunchersStreamlessApkShare() {
        assertEquals("com.example.app", request())
        assertNull(request(caller = "com.example.other"))
        assertNull(request(action = "android.intent.action.VIEW"))
        assertNull(request(type = "text/plain"))
        assertNull(request(explicit = true))
        assertNull(request(data = true))
        assertNull(request(stream = true))
    }

    @Test fun requiresMatchingValidPackageExtras() {
        assertNull(request(mishare = "com.example.other"))
        assertNull(request(pkg = null))
        assertNull(request(pkg = "../etc"))
        assertNull(request(pkg = "noseparator"))
    }
}
