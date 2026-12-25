package com.takekazex.hypertweak.hook.rules.module

import com.takekazex.hypertweak.hook.rules.module.SettingsHeaderPlacement.Placement
import com.takekazex.hypertweak.hook.rules.module.SettingsHeaderPlacement.Row
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsHeaderPlacementTest {
    private val device = Row(0x7f0b09cd, 0)
    private val apps = Row(0x7f0b0161, 5)
    private val timer = Row(0x7f0b0158, 6)
    private val more = Row(0x7f0b0a80, 7)

    @Test
    fun topJoinsTheAnchorCard() {
        assertEquals(Placement(1, 0), SettingsHeaderPlacement.top(listOf(device, more), device.id))
        assertNull(SettingsHeaderPlacement.top(listOf(more), device.id))
    }

    @Test
    fun bottomFollowsTheLastModuleInTheLowerHalf() {
        val lower = listOf(device, apps, timer, more)
        assertEquals(Placement(5, 0), bottom(lower + Row(9641, 0)))
        assertEquals(Placement(5, 7), bottom(lower + Row(666, 7)))
        assertEquals(Placement(4, 6), bottom(listOf(device, apps, timer, Row(666, 6), more)))
    }

    @Test
    fun bottomOpensItsOwnCardWithoutSuchAModule() {
        assertEquals(Placement(4, 8), bottom(listOf(device, apps, timer, more)))
        assertEquals(Placement(5, 8), bottom(listOf(device, Row(666, 0), apps, timer, more)))
    }

    private fun bottom(rows: List<Row>) = SettingsHeaderPlacement.bottom(rows, apps.id)
}
