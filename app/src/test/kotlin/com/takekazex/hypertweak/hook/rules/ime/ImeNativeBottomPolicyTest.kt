package com.takekazex.hypertweak.hook.rules.ime

import org.junit.Assert.*
import org.junit.Test

class ImeNativeBottomPolicyTest {
    @Test fun keysAndToolbarsCannotSupplyTheBottomSurfaceColor() {
        assertFalse(ImeNativeBottomPolicy.isSurface(100, 120, 1080, 700))
        assertFalse(ImeNativeBottomPolicy.isSurface(1080, 100, 1080, 700))
        assertFalse(ImeNativeBottomPolicy.isSurface(700, 700, 1080, 700))
        assertTrue(ImeNativeBottomPolicy.isSurface(1080, 600, 1080, 700))
        assertTrue(ImeNativeBottomPolicy.isSurface(810, 175, 1080, 700))
    }

    @Test fun midGrayContrastCrossingUsesLinearLightRatherThanRgbAverage() {
        assertEquals(0xFFFFFFFF.toInt(), ImeNativeBottomPolicy.iconColor(0xFF757575.toInt()))
        assertEquals(0xFF000000.toInt(), ImeNativeBottomPolicy.iconColor(0xFF767676.toInt()))
    }
}
