package com.takekazex.hypertweak.settings.contract

import org.junit.Assert.*
import org.junit.Test

class SignalSpacingTest {
    private val source = """<svg width="10" height="20" viewBox="0 0 10 20" fill="none"><g>""" +
        """<path id="signal_1_1" d="M1 2C1 3 2 4 3 4H4V8Z" fill="white"/>""" +
        """<path id="signal_1_3" d="M5 2V8H6Z" fill="white"/>""" +
        """<rect id="type_container" x="0" y="0" width="2" height="2"/></g></svg>"""

    @Test fun shiftsEachBarByItsLevelAndWidensTheCanvas() {
        val result = SignalSpacing.apply(source, .05f) // 1 unit on a 20-unit-high viewBox
        assertTrue(result, result.contains("""viewBox="0 0 13 20""""))
        assertTrue(result.contains("""<svg width="13""""))
        // Level 1 stays; x operands only.
        assertTrue(result.contains("""d="M1 2C1 3 2 4 3 4H4V8Z""""))
        // Level 3 moves two gaps: x + 2, y and V untouched.
        assertTrue(result.contains("""d="M7 2V8H8Z""""))
        assertTrue(result.contains("""<rect id="type_container" x="0""""))
    }

    @Test fun unsupportedOrNeutralInputIsReturnedUnchanged() {
        assertSame(source, SignalSpacing.apply(source, 0f))
        assertSame(source, SignalSpacing.apply(source, Float.NaN))
        val relative = source.replace("M5 2V8H6Z", "m5 2v6h1z")
        assertEquals(relative, SignalSpacing.apply(relative, .05f))
    }
}
