package com.takekazex.hypertweak.hook.rules.ime

import org.junit.Assert.*
import org.junit.Test

class ImeRaisePolicyTest {
    private fun desired(bottom: Int, padding: Int = 0) =
        ImeRaisePolicy.desiredPadding(600, bottom, padding, 144, 6)

    @Test fun insetHonoringKeyboardNeedsNoSecondRaise() {
        assertEquals(0, desired(456))
        assertEquals(0, desired(462))
        assertEquals(7, desired(463))
    }

    @Test fun repeatedLayoutsCountOurPaddingBackInWithoutAccumulation() {
        assertEquals(144, desired(600))
        repeat(10) { assertEquals(144, desired(456, 144)) }
        assertEquals(80, desired(536))
        repeat(10) { assertEquals(80, desired(456, 80)) }
    }

}
