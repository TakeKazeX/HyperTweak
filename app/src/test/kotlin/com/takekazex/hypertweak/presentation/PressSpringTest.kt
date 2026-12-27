package com.takekazex.hypertweak.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PressSpringTest {
    @Test fun `quick tap gives the same motion at any frame rate`() {
        fun run(step: Int): List<Float> {
            val spring = PressSpring()
            // Held for 48 ms, then released before the press has settled.
            return (step..240 step step).map { spring.advance(step / 1000f, pressed = it <= 48); spring.value }
        }
        val coarse = run(16)
        val fine = run(4).filterIndexed { i, _ -> i % 4 == 3 }
        coarse.zip(fine).forEach { (a, b) -> assertEquals(a, b, 1e-3f) }
        assertTrue(coarse[2] > 0.3f)
    }

    @Test fun `press and release both settle exactly`() {
        val spring = PressSpring()
        assertTrue((1..60).any { spring.advance(0.016f, pressed = true) })
        assertEquals(1f, spring.value, 0f)
        assertTrue((1..60).any { spring.advance(0.016f, pressed = false) })
        assertEquals(0f, spring.value, 0f)
    }
}
