package com.takekazex.hypertweak.hook.rules.systemui.island

import com.takekazex.hypertweak.hook.rules.systemui.island.policy.layout.FullIslandRow
import com.takekazex.hypertweak.hook.rules.systemui.island.policy.layout.IslandContentSize
import com.takekazex.hypertweak.hook.rules.systemui.island.policy.layout.ThreeIslandLayout

import org.junit.Assert.*
import org.junit.Test

class ThreeIslandAdaptiveLayoutTest {
    @Test fun `two occupied full islands keep their different natural content widths`() {
        val sizes = listOf(IslandContentSize(110, 230), IslandContentSize(70, 140))
        val row = FullIslandRow.calculate(2608, 1200, 170, 220, sizes, 12)!!
        assertEquals(2, row.size)
        assertEquals(listOf(340, 210), row.map { it.width })
        assertEquals(12, row[1].x - row[0].x - row[0].width)
        assertEquals(2608, row.first().x + row.last().x + row.last().width)
    }

    @Test fun `insufficient full width falls back without truncating templates`() {
        assertNull(FullIslandRow.calculate(900, 400, 100, 100,
            listOf(IslandContentSize(150, 300), IslandContentSize(180, 300)), 12))
        assertNotNull(ThreeIslandLayout.calculate(900, 400, 100, 100, 300, 240, 80, 12))
        assertNull(ThreeIslandLayout.calculate(600, 1400, 100, 100, 300, 240, 80, 12))
    }

}
