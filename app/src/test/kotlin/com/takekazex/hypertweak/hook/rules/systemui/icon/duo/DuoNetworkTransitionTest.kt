package com.takekazex.hypertweak.hook.rules.systemui.icon.duo

import org.junit.Assert.*
import org.junit.Test

class DuoNetworkTransitionTest {
    private val cell = DuoRepresentation(false, "5G", false)
    private val wifi = DuoRepresentation(true, null, false)

    @Test fun reversalPreservesTheVisibleMixture() {
        val transition = DuoNetworkTransition()
        assertFalse(transition.submit(cell, true))
        assertTrue(transition.submit(wifi, true))
        transition.advance(.35f)
        val before = transition.weights
        assertTrue(transition.submit(cell, true))
        transition.advance(0f)
        assertEquals(before, transition.weights)
        transition.advance(.5f)
        assertEquals(.175f, transition.weights[wifi]!!, .0001f)
        assertEquals(.825f, transition.weights[cell]!!, .0001f)
        transition.advance(1f)
        assertEquals(mapOf(cell to 1f), transition.weights)
    }

    @Test fun dampedCurveSettlesWithoutOvershootAtAnyFrameRate() {
        val motion = DuoNetworkTransition()
        motion.submit(cell, true)
        motion.submit(wifi, true)
        var last = 0f
        for (time in 0L..900L step 7L) {
            motion.advanceTime(time)
            val p = motion.weights[wifi] ?: 0f
            assertTrue(p >= last - .00001f && p <= 1f)
            assertEquals(1f, motion.weights.values.sum(), .00001f)
            last = p
        }
        assertEquals(mapOf(wifi to 1f), motion.weights)
        val sparse = DuoNetworkTransition()
        sparse.submit(cell, true); sparse.submit(wifi, true)
        sparse.advanceTime(103)
        val dense = DuoNetworkTransition()
        dense.submit(cell, true); dense.submit(wifi, true)
        for (time in 0L..103L) dense.advanceTime(time)
        assertEquals(sparse.weights[wifi]!!, dense.weights[wifi]!!, .000001f)
    }

}
