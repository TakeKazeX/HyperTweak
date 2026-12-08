package com.takekazex.hypertweak.hook.rules.systemui.icon

import org.junit.Assert.*
import org.junit.Test

class TwoRowIconLayoutTest {
    @Test fun rotationUsesCurrentBatteryBoundsAndAlwaysKeepsNfcOnTheFirstRow() {
        val nfc = TwoRowIconLayout.Item(0, 20f, true)
        val bluetooth = TwoRowIconLayout.Item(1, 18f, false)
        fun layout(batteryLeft: Int, batteryTop: Int, containerLeft: Int, containerTop: Int): Pair<Map<Int, Float>, TwoRowIconLayout.Anchors> {
            val anchors = TwoRowIconLayout.anchors(batteryLeft, batteryTop, 40, 24,
                containerLeft, containerTop, 27f)
            return TwoRowIconLayout.positions(listOf(nfc, bluetooth), anchors.upperRight,
                anchors.lowerRight, 4f, false) to anchors
        }
        val landscape = layout(700, 8, 400, 8)
        val portrait = layout(300, 12, 100, 12)
        assertEquals(280f, landscape.first.getValue(0), 0f)
        assertEquals(180f, portrait.first.getValue(0), 0f)
        assertEquals(12f, landscape.second.firstCenter, 0f)
        assertEquals(39f, landscape.second.secondCenter, 0f)
        // Moving the ancestor/header or changing both siblings' origin cannot affect packing.
        assertEquals(landscape, layout(1700, 108, 1400, 108))
        repeat(3) {
            layout(300, 12, 100, 12)
            assertEquals(landscape, layout(700, 8, 400, 8))
        }
    }

    private val icons = listOf(
        TwoRowIconLayout.Item(0, 12f, false), // Bluetooth
        TwoRowIconLayout.Item(1, 16f, true),  // Mobile
        TwoRowIconLayout.Item(2, 10f, false), // Alarm
        TwoRowIconLayout.Item(3, 20f, true)   // Wi-Fi
    )
    private fun positions(items: List<TwoRowIconLayout.Item>, rtl: Boolean = false) =
        TwoRowIconLayout.positions(items, upperRight = 100f, lowerRight = 124f, spacing = 4f, rtl = rtl)

    @Test fun oneSimCollapsesHeightButKeepsTheBatteryAnchorAcrossSimChanges() {
        val dual = TwoRowIconLayout.geometry(listOf(24, 24), 24, 3, paddingTop = 2, paddingBottom = 2)
        val single = TwoRowIconLayout.geometry(listOf(24), 24, 3, paddingTop = 2, paddingBottom = 2)
        assertEquals(2, dual.rowCount)
        assertEquals(55, dual.minimumHeight)
        assertEquals(1, single.rowCount)
        assertEquals(28, single.minimumHeight)
        assertEquals(dual.firstCenter, single.firstCenter, 0f)
        assertEquals(single.firstCenter, single.secondCenter, 0f)
        repeat(3) {
            assertEquals(single, TwoRowIconLayout.geometry(listOf(24), 24, 3, 2, 2))
            assertEquals(dual, TwoRowIconLayout.geometry(listOf(24, 24), 24, 3, 2, 2))
        }
        val largeFont = TwoRowIconLayout.geometry(listOf(40), 24, 3, 2, 2)
        assertEquals(44, largeFont.minimumHeight)
        assertTrue(largeFont.firstCenter + 20 <= largeFont.minimumHeight)
    }

    @Test fun networkAndStatusRowsPackIndependentlyAroundTheBattery() {
        val result = positions(icons)
        assertEquals(80f, result.getValue(3), 0f)
        assertEquals(60f, result.getValue(1), 0f)
        assertEquals(114f, result.getValue(2), 0f)
        assertEquals(98f, result.getValue(0), 0f)
        assertTrue(result.getValue(3) + 20f <= 100f)
        assertEquals(124f, result.getValue(2) + 10f, 0f)
    }

}
