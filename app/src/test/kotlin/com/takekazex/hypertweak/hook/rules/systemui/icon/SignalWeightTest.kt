package com.takekazex.hypertweak.hook.rules.systemui.icon

import com.takekazex.hypertweak.settings.contract.SignalWeight
import org.junit.Assert.*
import org.junit.Test

class SignalWeightTest {
    @Test fun invalidValuesDrawNoStroke() {
        for (value in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertEquals(0f, SignalWeight.strokeWidth(value))
        }
        assertEquals(1f, SignalWeight.normalize(2f))
    }

    /** The built-in stacked art has a 1.35-unit row gap; the maximum stroke must leave 0.45. */
    @Test fun maximumStrokeKeepsTheRowGap() {
        for (weight in listOf(.12345f, .5f, 1f, 2f)) {
            val width = SignalWeight.strokeWidth(weight)
            assertEquals(weight.coerceAtMost(1f) * .9f, width, .00001f)
            assertTrue(1.35f - width >= .45f - .00001f)
        }
    }
}
