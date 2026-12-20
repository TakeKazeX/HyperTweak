package com.takekazex.hypertweak.hook.rules.shared

import org.junit.Assert.assertEquals
import org.junit.Test

class AirPodsAdaptiveAncPolicyTest {
    @Test
    fun `ancValue rewrites only AirPods off command when enabled`() {
        assertEquals("04", AirPodsScope.ancValue("01", true, AirPodsScope.AIRPODS_TYPE))
        assertEquals("04", AirPodsScope.ancValue("01", true, AirPodsScope.AIRPODS_HEADPHONES_TYPE))
        assertEquals("01", AirPodsScope.ancValue("01", false, AirPodsScope.AIRPODS_TYPE))
        assertEquals("01", AirPodsScope.ancValue("01", true, 1))
        assertEquals("02", AirPodsScope.ancValue("02", true, AirPodsScope.AIRPODS_TYPE))
        assertEquals("03", AirPodsScope.ancValue("03", true, AirPodsScope.AIRPODS_TYPE))
    }

    @Test
    fun `settingsCommandCode maps only AirPods off mode to adaptive when enabled`() {
        assertEquals("04", AirPodsScope.settingsCommandCode(2, "01", true, true))
        assertEquals("01", AirPodsScope.settingsCommandCode(2, "01", false, true))
        assertEquals("01", AirPodsScope.settingsCommandCode(2, "01", true, false))
        assertEquals("02", AirPodsScope.settingsCommandCode(1, "02", true, true))
        assertEquals("03", AirPodsScope.settingsCommandCode(3, "03", true, true))
    }

    @Test
    fun `settingsAncCode highlights third slot only for AirPods adaptive report when enabled`() {
        assertEquals(2, AirPodsScope.settingsAncCode("04", 0, true, true))
        assertEquals(0, AirPodsScope.settingsAncCode("04", 0, false, true))
        assertEquals(0, AirPodsScope.settingsAncCode("04", 0, true, false))
        assertEquals(1, AirPodsScope.settingsAncCode("02", 1, true, true))
        assertEquals(3, AirPodsScope.settingsAncCode("03", 3, true, true))
    }
}
