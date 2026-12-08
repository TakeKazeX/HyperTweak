package com.takekazex.hypertweak.hook.rules.systemui.icon.left

import org.junit.Assert.assertEquals
import org.junit.Test

class LeftCarrierSwapPolicyTest {
    private val native = LeftCarrierSwapPolicy.NATIVE

    @Test fun hostClockOrAlarmNeverHidesTheIcons() {
        // Carrier gone: the host is showing its clock or alarm, which the icons follow in a row.
        for (icons in listOf(false, true)) for (intro in listOf(false, true)) {
            assertEquals(native, LeftCarrierSwapPolicy.resolve(carrierShown = false, iconsShown = icons, introActive = intro))
        }
    }

    @Test fun visibleIconsTakeTheCarrierPlaceAndHandItBack() {
        val icons = LeftCarrierSwapPolicy.resolve(carrierShown = true, iconsShown = true, introActive = false)
        assertEquals(0f, icons.carrierAlpha)
        assertEquals(1f, icons.iconsAlpha)
        val carrier = LeftCarrierSwapPolicy.resolve(carrierShown = true, iconsShown = false, introActive = false)
        assertEquals(1f, carrier.carrierAlpha)
        assertEquals(0f, carrier.iconsAlpha)
    }

}
