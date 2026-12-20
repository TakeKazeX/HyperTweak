package com.takekazex.hypertweak.hook.rules.systemui.volume.anc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeadsetAncModeTest {
    @Test
    fun `maps AirPods air_anc codes to modes and back`() {
        assertEquals(HeadsetAncMode.OFF, HeadsetAncMode.fromAirCode("01"))
        assertEquals(HeadsetAncMode.ON, HeadsetAncMode.fromAirCode("02"))
        assertEquals(HeadsetAncMode.TRANSPARENT, HeadsetAncMode.fromAirCode("03"))
        assertEquals(HeadsetAncMode.ADAPTIVE, HeadsetAncMode.fromAirCode("04"))
        assertNull(HeadsetAncMode.fromAirCode("00"))
        assertNull(HeadsetAncMode.fromAirCode(null))
        HeadsetAncMode.entries.forEach { mode ->
            assertEquals(mode, HeadsetAncMode.fromAirCode(mode.airCode))
        }
    }

    @Test
    fun `maps MiLink HeadsetInfo modes and offers no adaptive`() {
        assertEquals(HeadsetAncMode.OFF, HeadsetAncMode.fromMiLinkMode(0))
        assertEquals(HeadsetAncMode.ON, HeadsetAncMode.fromMiLinkMode(1))
        assertEquals(HeadsetAncMode.TRANSPARENT, HeadsetAncMode.fromMiLinkMode(2))
        assertNull(HeadsetAncMode.fromMiLinkMode(-1))
        assertEquals(
            listOf(HeadsetAncMode.ON, HeadsetAncMode.TRANSPARENT, HeadsetAncMode.OFF),
            HeadsetAncMode.MILINK_MODES,
        )
    }

    @Test
    fun `computes commutative extra showX offset alongside AppVolume`() {
        assertEquals(180, HeadsetAncMode.additionalShowXOffset(ancRowWidth = 240, nativeWidth = 60, appStripWidth = 0))
        assertEquals(80, HeadsetAncMode.additionalShowXOffset(ancRowWidth = 240, nativeWidth = 60, appStripWidth = 100))
        assertEquals(0, HeadsetAncMode.additionalShowXOffset(ancRowWidth = 240, nativeWidth = 60, appStripWidth = 220))
        assertEquals(0, HeadsetAncMode.additionalShowXOffset(ancRowWidth = 50, nativeWidth = 60, appStripWidth = 0))
    }
}
