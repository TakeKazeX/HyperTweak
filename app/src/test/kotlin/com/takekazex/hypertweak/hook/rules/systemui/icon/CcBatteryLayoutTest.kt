package com.takekazex.hypertweak.hook.rules.systemui.icon

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `MiuiBatteryMeterView.onLayout` puts the icon container at the leading edge and the percentage
 * after it; the "left" switch re-lays the pair on the leading side.
 */
class CcBatteryLayoutTest {
    @Test
    fun ltrPutsThePercentFirstAndKeepsThePairWidth() {
        val (percent, icon) = CcBatteryLayout.percentLeading(
            leading = CcBatteryLayout.leadingEdge(viewWidth = 200, paddingStart = 6, rtl = false),
            rtl = false,
            iconWidth = 30,
            percentWidth = 24
        )

        assertEquals(CcBatterySpan(6, 30), percent)
        assertEquals(CcBatterySpan(30, 60), icon)
    }

    @Test
    fun rtlMirrorsTheSamePairInsideTheTrailingPadding() {
        val (percent, icon) = CcBatteryLayout.percentLeading(
            leading = CcBatteryLayout.leadingEdge(viewWidth = 200, paddingStart = 6, rtl = true),
            rtl = true,
            iconWidth = 30,
            percentWidth = 24
        )

        // The leading edge is the right side in RTL: the icon keeps the outer edge and the
        // percentage sits inboard of it.
        assertEquals(CcBatterySpan(170, 194), percent)
        assertEquals(CcBatterySpan(140, 170), icon)
    }

}
