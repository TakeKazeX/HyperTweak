package com.takekazex.hypertweak.hook.rules.systemui.gesturebar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherHomePolicyTest {

    @Test fun `desktop suppresses only while the launcher task owns the display`() {
        val home = LauncherHomeProbe(topTaskIsHome = true, keyguardLocked = false)
        assertTrue(LauncherHomePolicy.resolve(home, overviewOnScreen = false, previous = false))
        val app = LauncherHomeProbe(topTaskIsHome = false, keyguardLocked = false)
        assertFalse(LauncherHomePolicy.resolve(app, overviewOnScreen = false, previous = true))
    }

    @Test fun `keyguard and recents always win over the desktop answer`() {
        // The launcher task is still the newest one behind the lock screen; the bar is stock there.
        assertFalse(LauncherHomePolicy.resolve(
            LauncherHomeProbe(topTaskIsHome = true, keyguardLocked = true),
            overviewOnScreen = false, previous = true))
        // HYOS runs Recents inside the launcher activity, so the newest task keeps being Home.
        assertFalse(LauncherHomePolicy.resolve(
            LauncherHomeProbe(topTaskIsHome = true, keyguardLocked = false),
            overviewOnScreen = true, previous = true))
    }

}
