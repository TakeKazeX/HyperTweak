package com.takekazex.hypertweak.hook.rules.systemui.island

import com.takekazex.hypertweak.hook.rules.systemui.island.policy.layout.IslandContentSize
import com.takekazex.hypertweak.hook.rules.systemui.island.policy.layout.ThreeIslandLayout
import com.takekazex.hypertweak.hook.rules.systemui.island.policy.spectrum.SmallIslandSpectrum

import org.junit.Assert.*
import org.junit.Test

class SmallIslandSpectrumTest {
    @Test fun `two islands can admit spectrum without reserving an empty opposite seat`() {
        val row = ThreeIslandLayout(200, 600, 80, 820, false, 1200)
        val size = IslandContentSize(90, 90)
        // Left has no room for an occupied third island, but it is empty here.
        assertNotNull(SmallIslandSpectrum.choose(row, size, 20, 190, 100, 0, 0, false, 0))
        assertNull(SmallIslandSpectrum.choose(row, size, 20, 190, 100, 0, 0, false, 102))
        assertNull(SmallIslandSpectrum.choose(row, size, 20, 190, 250, 0, 0, false, 0))
        assertNull(SmallIslandSpectrum.choose(row, size, 20, 190, 100, 0, 0, true, 0))
        assertNull(SmallIslandSpectrum.choose(row, size, 20, 190, 100, 0, 0, false, -1))
        val geometry = SmallIslandSpectrum.ReturnGeometry("media", row, size, 20, 190, 100, 0, 0, 0)
        assertEquals(180, geometry.target(820, 102)!!.width)
    }

    private val layout = ThreeIslandLayout(320, 430, 250, 770, false, 1200)
    private val content = IslandContentSize(80, 100)
    private fun choose(left: Boolean, clock: Int = 100, battery: Int = 100, safeLeft: Int = 0, safeRight: Int = 0) =
        SmallIslandSpectrum.choose(layout, content, 20, clock, battery, safeLeft, safeRight, left, 50)

    @Test fun `current side wins when both sides have sufficient space`() {
        assertEquals(true, choose(true)!!.left)
        assertEquals(false, choose(false)!!.left)
        assertEquals(120, choose(true)!!.frame.x)
        assertEquals(770, choose(false)!!.frame.x)
        assertEquals(content, choose(true)!!.frame.content)
    }

    @Test fun `insufficient current seat keeps the cover instead of moving music to the other side`() {
        assertNull(choose(true, clock = 200))
        assertNull(choose(false, battery = 300))
        assertEquals(false, choose(false, clock = 200)!!.left)
        assertEquals(true, choose(true, battery = 300)!!.left)
        assertNull(choose(false, clock = 200, battery = 300))
    }

}
