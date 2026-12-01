package com.takekazex.hypertweak.settings.contract

import com.takekazex.hypertweak.settings.contract.ControlCenterSizes.Element
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlCenterSizesTest {
    @Test fun parsesColumnsByRowsTokens() {
        assertEquals(Size(3, 1), ControlCenterSizes.parse(" 3X1 "))
        assertNull(ControlCenterSizes.parse(""))
        assertNull(ControlCenterSizes.parse("5x1"))
        assertNull(ControlCenterSizes.parse("2x"))
        assertNull(ControlCenterSizes.parse("0x2"))
    }

    @Test fun everyPresetFitsTheGridAndIncludesTheStockSize() {
        Element.entries.forEach { element ->
            assertTrue(element.name, element.stock in element.presets)
            element.presets.forEach { size ->
                assertEquals(size, ControlCenterSizes.parse(size.token))
                assertEquals(size, ControlCenterSizes.resolve(element, size.token))
            }
        }
    }

    @Test fun legacyTokensMapToTheNearestPresetWithTheSameColumns() {
        // Older builds offered taller cards, wide-short sliders and three-column media.
        assertEquals(Size(1, 1), ControlCenterSizes.resolve(Element.CARD, "1x2"))
        assertEquals(Size(2, 1), ControlCenterSizes.resolve(Element.CARD, "2x2"))
        assertEquals(Size(2, 1), ControlCenterSizes.resolve(Element.SLIDER, "2x2"))
        assertEquals(Size(2, 2), ControlCenterSizes.resolve(Element.MEDIA, "2x3"))
        assertNull(ControlCenterSizes.resolve(Element.MEDIA, "3x2"))
        assertNull(ControlCenterSizes.resolve(Element.SLIDER, "4x2"))
    }

    @Test fun cardMapEditsKeepOtherEntriesAndDropInvalidOnes() {
        val raw = "wifi=1x1, CELL=2x2,bt=9x9,=2x1,broken"
        assertEquals(mapOf("wifi" to Size(1, 1), "cell" to Size(2, 1)), ControlCenterSizes.parseCardSizes(raw))
        assertEquals("wifi=1x1,cell=2x1,bt=4x1", ControlCenterSizes.withCardSize(raw, "BT", Size(4, 1)))
        assertEquals("cell=2x1", ControlCenterSizes.withCardSize(raw, "wifi", null))
    }

    @Test fun specListsAreTrimmedLowercaseAndDistinct() {
        assertEquals(setOf("flashlight", "miui:x"), ControlCenterSizes.parseSpecs(" Flashlight,,miui:X ,flashlight"))
        assertEquals("a,b", ControlCenterSizes.writeSpecs(listOf("A", " b", "a", "")))
    }

    @Test
    fun hostTilesDropCardsAndEditAndKeepComponentCase() {
        val raw = "wifi,cell,airplane,BT,flashlight,custom(com.miui.screenrecorder/.service.QuickService),edit,Flashlight"
        assertEquals(
            listOf("airplane", "flashlight", "custom(com.miui.screenrecorder/.service.QuickService)"),
            ControlCenterSizes.parseHostTiles(raw)
        )
        assertEquals(
            "com.miui.screenrecorder/.service.QuickService",
            ControlCenterSizes.customTileComponent("custom(com.miui.screenrecorder/.service.QuickService)")
        )
        assertNull(ControlCenterSizes.customTileComponent("flashlight"))
    }
}
