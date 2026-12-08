package com.takekazex.hypertweak.hook.rules.systemui.notification

import org.junit.Assert.*
import org.junit.Test

class NotificationTextColorPolicyTest {
    @Test fun dragDownHandoverRetainsHeadsUpBranchUntilBothNativeFlagsClear() {
        assertTrue(NotificationTextColorPolicy.isHeadsUp(true, false))
        assertTrue(NotificationTextColorPolicy.isHeadsUp(false, true))
        assertTrue(NotificationTextColorPolicy.isHeadsUp(true, true))
        assertFalse(NotificationTextColorPolicy.isHeadsUp(false, false))
    }

    @Test fun neutralizationPreservesStockAlphaAndUnrelatedAppColors() {
        val stock = setOf(0x99334455.toInt(), 0xff334455.toInt())
        assertEquals(0x99000000.toInt(), NotificationTextColorPolicy.replaceStock(0x99334455.toInt(), stock, false))
        assertEquals(0x99ffffff.toInt(), NotificationTextColorPolicy.replaceStock(0x99334455.toInt(), stock, true))
        assertEquals(0xff125678.toInt(), NotificationTextColorPolicy.replaceStock(0xff125678.toInt(), stock, true))
        assertEquals(0x00125678, NotificationTextColorPolicy.replaceStock(0x00125678, stock, false))
    }

}
