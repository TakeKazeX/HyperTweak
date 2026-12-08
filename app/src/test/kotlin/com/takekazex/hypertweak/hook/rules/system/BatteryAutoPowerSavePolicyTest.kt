package com.takekazex.hypertweak.hook.rules.system

import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryAutoPowerSavePolicyTest {
    private fun target(
        level: Int = 100, charging: Boolean = false, enabled: Boolean = true,
        exitWhenCharging: Boolean = true, threshold: Int = 20, justPlugged: Boolean = false, justUnplugged: Boolean = false,
    ) = BatteryAutoPowerSavePolicy.target(enabled, threshold, charging, exitWhenCharging, level, justPlugged, justUnplugged)

    @Test fun `plug edge closes saver once at every battery level`() {
        for (level in listOf(0, 5, 20, 100)) {
            assertEquals(false, target(level, charging = true, justPlugged = true))
            assertEquals(null, target(level, charging = true))
        }
    }
    @Test fun `manual enable while charging survives later samples and notifications`() {
        assertEquals(false, target(charging = true, justPlugged = true))
        repeat(20) { assertEquals(null, target(charging = true)) }
        assertEquals(null, target(5, charging = true))
    }

    @Test fun `unplug within threshold restores saver even with automatic enable off`() {
        for (level in listOf(0, 10, 19, 20)) {
            assertEquals(true, target(level, enabled = false, justUnplugged = true))
            assertEquals(null, target(level, enabled = false))
        }
    }

}
