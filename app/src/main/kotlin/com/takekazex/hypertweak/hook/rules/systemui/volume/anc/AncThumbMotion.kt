package com.takekazex.hypertweak.hook.rules.systemui.volume.anc

import kotlin.math.abs
import kotlin.math.exp

/**
 * Sole owner of the noise-control thumb's X, in pixels.
 *
 * The drawn position is [target] plus an offset that a critically damped spring takes to zero.
 * [retarget] moves the difference into the offset, so the thumb never jumps, and asking for the
 * current target again changes nothing: a state callback cannot cut a running glide short.
 */
internal class AncThumbMotion {
    var target = 0f
        private set
    private var offset = 0f
    private var velocity = 0f
    private var lastFrame = UNSET

    val position: Float get() = target + offset

    fun snap(value: Float) {
        target = value
        settle()
    }

    /** Glides to [value] from the drawn position, keeping any running motion's velocity. */
    fun retarget(value: Float) {
        offset += target - value
        target = value
    }

    /** Tracks a finger 1:1 while an earlier [retarget] offset still decays. */
    fun follow(value: Float) {
        target = value
    }

    /** Advances to the frame at [now] (ms). Returns whether another frame is needed. */
    fun advance(now: Long): Boolean {
        if (offset == 0f && velocity == 0f) return false
        val time = if (lastFrame == UNSET) 0f else (now - lastFrame).coerceIn(0L, MAX_FRAME_MS) / 1000f
        lastFrame = now
        val coefficient = velocity + RATE * offset
        val decay = exp(-RATE * time)
        offset = (offset + coefficient * time) * decay
        velocity = (velocity - RATE * coefficient * time) * decay
        if (abs(offset) < REST_PX && abs(velocity) < REST_PX_PER_SECOND) settle()
        return offset != 0f
    }

    private fun settle() {
        offset = 0f
        velocity = 0f
        lastFrame = UNSET
    }

    private companion object {
        const val UNSET = -1L
        const val MAX_FRAME_MS = 64L
        /** Critical damping rate; about 95 % of the distance in 190 ms. */
        const val RATE = 25f
        const val REST_PX = 0.25f
        const val REST_PX_PER_SECOND = 10f
    }
}
