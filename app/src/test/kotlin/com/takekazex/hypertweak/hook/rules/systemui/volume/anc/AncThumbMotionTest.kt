package com.takekazex.hypertweak.hook.rules.systemui.volume.anc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AncThumbMotionTest {
    @Test
    fun repeatedAndChangedTargetsNeverMoveTheDrawnThumb() {
        val motion = AncThumbMotion().apply { snap(0f); retarget(400f) }
        for (frame in 0L..5L) motion.advance(frame * 8)
        val mid = motion.position
        assertTrue(mid > 0f && mid < 400f)
        motion.retarget(400f)
        assertEquals(mid, motion.position, 0.001f)
        motion.retarget(200f)
        assertEquals(mid, motion.position, 0.001f)
        var now = 40L
        while (motion.advance(now)) { now += 8; assertTrue(now < 1000) }
        assertEquals(200f, motion.position, 0f)
        assertFalse(motion.advance(now + 8))
    }
}
