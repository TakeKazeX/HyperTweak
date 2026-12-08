package com.takekazex.hypertweak.hook.rules.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AirPodsScopeTest {
    @Test
    fun onlyAirPodsAndAirPodsMaxAreInScope() {
        assertTrue(AirPodsScope.isAirPodsType(5))
        assertTrue(AirPodsScope.isAirPodsType(6))
        assertFalse(AirPodsScope.isAirPodsType(0))
        assertFalse(AirPodsScope.isAirPodsType(1))
        assertFalse(AirPodsScope.isAirPodsType(null))

        assertTrue(AirPodsScope.isAirPodsInfo(HeadsetDeviceInfo(5)))
        assertTrue(AirPodsScope.isAirPodsInfo(HeadsetDeviceInfo(6)))
        assertFalse(AirPodsScope.isAirPodsInfo(HeadsetDeviceInfo(1)))
        assertTrue(AirPodsScope.isAirPodsScope(HeadsetDeviceInfo(5)))
        assertFalse(AirPodsScope.isAirPodsScope(HeadsetDeviceInfo(1)))
        assertFalse(AirPodsScope.isAirPodsInfo(OppoPodsInfo()))
        assertFalse(AirPodsScope.isAirPodsInfo(null))
        assertNull(AirPodsScope.headsetType(null))
    }

    @Test
    fun spatialAudioRequiresBothTheSwitchAndAirPodsScope() {
        val original = "01"
        val types = listOf(5, 6, 1, null)
        for (type in types) {
            assertEquals(
                if (type == 5 || type == 6) "00" else original,
                AirPodsScope.spatialValue(original, disableSpatialAudio = true, type = type)
            )
            assertEquals(
                original,
                AirPodsScope.spatialValue(original, disableSpatialAudio = false, type = type)
            )
        }
    }

    private class HeadsetDeviceInfo(
        @JvmField val type: Int,
        @JvmField val mac: String = "AA:BB:CC:DD:EE:FF"
    )

    private class OppoPodsInfo
}
