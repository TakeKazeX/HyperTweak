package com.takekazex.hypertweak.hook.rules.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraMasterLiveSizeBindingTest {
    @Test
    fun `boundSize substitutes mismatched sizes per type`() {
        // 超清实况 must NOT keep the 16:9 pin (the 2026-08-28 green-screen regression).
        assertEquals(1728 to 1296, CameraMasterLiveSizeBinding.boundSize("0", 2304, 1296))
        // movement types keep the proven 16:9 pin
        assertEquals(2304 to 1296, CameraMasterLiveSizeBinding.boundSize("3", 2560, 1440))
        // swapped orientation is also substituted (same convention as the previous global pin)
        assertEquals(2304 to 1296, CameraMasterLiveSizeBinding.boundSize("2", 1296, 2304))
    }
}
