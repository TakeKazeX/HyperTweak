package com.takekazex.hypertweak.settings.contract

import com.takekazex.hypertweak.settings.contract.ControlCenterSizes.Element
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ControlCenterSizesTest {
    @Test fun parsesColumnsByRowsTokens() {
        assertEquals(Size(3, 1), ControlCenterSizes.parse(" 3X1 "))
        assertNull(ControlCenterSizes.parse(""))
        assertNull(ControlCenterSizes.parse("5x1"))
        assertNull(ControlCenterSizes.parse("2x"))
        assertNull(ControlCenterSizes.parse("0x2"))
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

}
