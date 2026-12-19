package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import org.junit.Assert.assertEquals
import org.junit.Test

class FiveGTilePolicyTest {
    @Test
    fun `resolveState disables tile when incapable or in airplane mode`() {
        assertEquals(
            FiveGTilePolicy.STATE_UNAVAILABLE,
            FiveGTilePolicy.resolveState(capable = false, airplaneModeOn = false, userFiveGEnabled = true),
        )
        assertEquals(
            FiveGTilePolicy.STATE_UNAVAILABLE,
            FiveGTilePolicy.resolveState(capable = true, airplaneModeOn = true, userFiveGEnabled = true),
        )
        assertEquals(
            FiveGTilePolicy.STATE_ACTIVE,
            FiveGTilePolicy.resolveState(capable = true, airplaneModeOn = false, userFiveGEnabled = true),
        )
        assertEquals(
            FiveGTilePolicy.STATE_INACTIVE,
            FiveGTilePolicy.resolveState(capable = true, airplaneModeOn = false, userFiveGEnabled = false),
        )
    }

    @Test
    fun `appendSpecIfMissing appends exact token without duplicating or substring matching`() {
        assertEquals("ht_5g", FiveGTilePolicy.appendSpecIfMissing(""))
        assertEquals("wifi,bt,ht_5g", FiveGTilePolicy.appendSpecIfMissing("wifi,bt"))
        assertEquals("wifi,ht_5g,bt", FiveGTilePolicy.appendSpecIfMissing("wifi,ht_5g,bt"))
        assertEquals("wifi, ht_5g ,bt", FiveGTilePolicy.appendSpecIfMissing("wifi, ht_5g ,bt"))
        assertEquals("wifi,ht_5g_extra,ht_5g", FiveGTilePolicy.appendSpecIfMissing("wifi,ht_5g_extra"))
    }
}
