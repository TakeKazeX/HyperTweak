package com.takekazex.hypertweak.hook.rules.systemui.lockscreen

import org.junit.Assert.assertEquals
import org.junit.Test

class BottomIndicationScrollTest {
    @Test fun fittingTextAndRoundingNoiseNeverScroll() {
        val scroll = BottomIndicationScroll()
        for (overflow in listOf(-10, 0, 1)) {
            assertEquals(0f, scroll.offset(0, overflow, 100f), 0f)
            assertEquals(0f, scroll.offset(5000, overflow, 100f), 0f)
        }
    }

    @Test fun pausesAtBothEndsAndReturnsWithoutWrapping() {
        val scroll = BottomIndicationScroll()
        assertEquals(0f, scroll.offset(0, 20, 100f), 0f)
        for (time in 16L..1488L step 16) assertEquals(0f, scroll.offset(time, 20, 100f), 0f)
        var offset = 0f
        for (time in 1504L..1792L step 16) offset = scroll.offset(time, 20, 100f)
        assertEquals(20f, offset, 0f)
        assertEquals(20f, scroll.offset(1808, 20, 100f), 0f)
        assertEquals(20f, scroll.offset(3000, 20, 100f), 0f)
        for (time in 3016L..3600L step 16) offset = scroll.offset(time, 20, 100f)
        assertEquals(0f, offset, 0f)
        assertEquals(0f, scroll.offset(3616, 20, 100f), 0f)
    }

}
