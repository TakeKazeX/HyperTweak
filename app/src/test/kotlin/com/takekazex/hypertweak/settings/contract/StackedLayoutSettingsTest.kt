package com.takekazex.hypertweak.settings.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StackedLayoutSettingsTest {
    private fun decode(vararg values: Pair<String, Any>) = IconConfigDecoder.decode(mapOf(*values)::get)

    @Test fun outOfRangeValuesClampAndDefaultsAreNeutral() {
        val defaults = decode()
        assertEquals(100, defaults.stacked.sizePercent)
        assertEquals(0f, defaults.stacked.marginStart)
        assertEquals(0f, defaults.cellular.typeMarginEnd)
        val clamped = decode(
            IconSettingsKeys.KEY_ICON_STACKED_SIZE to 400,
            IconSettingsKeys.KEY_ICON_STACKED_MARGIN_START to -3f,
            IconSettingsKeys.KEY_ICON_STACKED_MARGIN_END to Float.NaN,
            IconSettingsKeys.KEY_ICON_TYPE_MARGIN_START to -99f,
            IconSettingsKeys.KEY_ICON_TYPE_MARGIN_END to 99f)
        assertEquals(StackedSpacing.SIZE_RANGE_PERCENT.last, clamped.stacked.sizePercent)
        assertEquals(StackedSpacing.MARGIN_RANGE_DP.start, clamped.stacked.marginStart)
        assertEquals(StackedSpacing.DEFAULT_MARGIN_DP, clamped.stacked.marginEnd)
        assertEquals(StackedSpacing.TYPE_MARGIN_RANGE_DP.start, clamped.cellular.typeMarginStart)
        assertEquals(StackedSpacing.TYPE_MARGIN_RANGE_DP.endInclusive, clamped.cellular.typeMarginEnd)
    }

    @Test fun stackedBoxRepublishesAndTypeMarginsReloadTheTypeHooker() {
        val base = decode()
        val sized = IconConfigReload.domains(base, decode(IconSettingsKeys.KEY_ICON_STACKED_SIZE to 80))!!
        assertTrue(IndependentIconDomain.MOBILE_SIGNAL in sized)
        val margin = IconConfigReload.domains(base, decode(IconSettingsKeys.KEY_ICON_STACKED_MARGIN_END to 2f))!!
        assertTrue(IndependentIconDomain.MOBILE_SIGNAL in margin)
        val type = IconConfigReload.domains(base, decode(IconSettingsKeys.KEY_ICON_TYPE_MARGIN_START to -1f))!!
        assertEquals(setOf(IndependentIconDomain.CELLULAR_TYPE), type)
    }
}
