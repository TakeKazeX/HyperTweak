package com.takekazex.hypertweak.hook.rules.systemui.island

import com.takekazex.hypertweak.hook.rules.systemui.island.policy.layout.IslandContentSize
import com.takekazex.hypertweak.hook.rules.systemui.island.policy.layout.PortraitIslandLayout

import org.junit.Assert.*
import org.junit.Test

class PortraitIslandLayoutTest {
    @Test fun `short icon side loses mirrored blank width but camera remains at physical centre`() {
        val content = IslandContentSize(93, 216)
        val row = PortraitIslandLayout.calculate(1200, 2608, 170, 170, content, 72, 100, 12, true, true)!!
        assertEquals(381, row.bigWidth)
        assertEquals(600, row.bigX + content.left + 36)
        assertEquals(123, 216 * 2 + 72 - row.bigWidth)
        assertTrue(row.leftX >= 170)
        assertTrue(row.rightX + 100 <= 1030)
        assertEquals(12, row.bigX - row.leftX - 100)
        assertEquals(12, row.rightX - row.bigX - row.bigWidth)
    }

    @Test fun `a long left text is narrowed to its seat instead of restoring the mirrored placeholder`() {
        // Download summary measured on device: icon + file name 539, percentage ring 175.
        val content = IslandContentSize(539, 175)
        val fitted = PortraitIslandLayout.fit(1200, 2608, 170, 170, content, 72, 102, 12, true, true)!!
        assertEquals(564 - 170 - 102 - 12, fitted.left)
        assertEquals(175, fitted.right)
        val row = PortraitIslandLayout.calculate(1200, 2608, 170, 170, content, 72, 102, 12, true, true)!!
        assertEquals(564, row.bigX + fitted.left)
        assertEquals(fitted.left + 72 + 175, row.bigWidth)
        assertEquals(170, row.leftX)
    }

}
