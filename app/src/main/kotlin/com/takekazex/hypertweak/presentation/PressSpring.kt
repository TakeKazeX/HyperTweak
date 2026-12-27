package com.takekazex.hypertweak.presentation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Press progress (0 at rest, 1 held) on Folme's `spring(damping, response)` curves. Each step is
 * the exact solution from the current value and velocity, so it does not depend on the frame rate
 * and a release in mid-press turns around smoothly.
 */
internal class PressSpring {
    var value = 0f
        private set
    private var velocity = 0f

    /** Advances toward the held or resting state; true once it has settled there. */
    fun advance(seconds: Float, pressed: Boolean): Boolean {
        val target = if (pressed) 1f else 0f
        val damping = if (pressed) DOWN_DAMPING else UP_DAMPING
        val omega = 2f * PI.toFloat() / if (pressed) DOWN_RESPONSE else UP_RESPONSE
        val offset = value - target
        val decay = exp(-damping * omega * seconds)
        val drift = velocity + damping * omega * offset
        if (damping < 1f) {
            val damped = omega * sqrt(1f - damping * damping)
            val c = cos(damped * seconds)
            val s = sin(damped * seconds)
            val next = decay * (offset * c + drift / damped * s)
            velocity = -damping * omega * next + decay * (drift * c - offset * damped * s)
            value = target + next
        } else {
            value = target + (offset + drift * seconds) * decay
            velocity = (velocity - omega * drift * seconds) * decay
        }
        val settled = abs(value - target) < 0.002f && abs(velocity) < 0.02f
        if (settled) {
            value = target
            velocity = 0f
        }
        return settled
    }

    private companion object {
        const val DOWN_DAMPING = 1f
        const val DOWN_RESPONSE = 0.2f
        const val UP_DAMPING = 0.95f
        const val UP_RESPONSE = 0.35f
    }
}
