package com.takekazex.hypertweak.hook.rules.systemui.gesturebar

import android.animation.ValueAnimator
import android.view.animation.PathInterpolator

/**
 * Idle auto-hide of the primary display's gesture bar: shown on any wake event, faded out after
 * [idleMs] without one.
 *
 * The fade is a draw-time multiplier ([drawAlpha]) applied by the handle's onDraw hook, never a
 * write to `View.alpha`. SystemUI already has three writers of that property (the HyperOS
 * home-handle visibility controller, the press animator and the Recents phase machine with its
 * recorded host alpha); a fourth would corrupt the value the others restore. This layer
 * multiplies whatever they decide, so none of them can see it.
 *
 * Every method runs on the SystemUI main thread.
 */
internal class GestureBarIdleController(
    private val scheduler: GestureBarScheduler,
    private val fader: Fader,
    /** Asks for a fresh task answer and returns the moment it was asked. */
    private val requestEvidence: () -> Long,
    /** Whether the bar may fade now, given evidence requested at the passed moment. */
    private val mayHide: (evidenceSince: Long) -> Boolean,
    private val repaint: () -> Unit,
    /** Reports each idle decision, so a bar that never hides can be explained from the log. */
    private val onDecision: (evidenceSince: Long, fade: Boolean) -> Unit = { _, _ -> },
    private val idleMs: Long = IDLE_MS,
) {
    /** Drives one value from a start to an end; the Android implementation is [AnimatorFader]. */
    interface Fader {
        fun start(from: Float, to: Float, durationMs: Long, onValue: (Float) -> Unit)
        fun cancel()
    }

    /** The alpha multiplier the draw hook applies right now. */
    var drawAlpha = 1f
        private set

    /** Where the bar is heading; differs from [drawAlpha] only while fading. */
    var target = 1f
        private set

    private var idleTask: Runnable? = null
    private var decideTask: Runnable? = null

    /** Shows the bar (fading in when it was hidden) and restarts the idle countdown. */
    fun wake() {
        cancelTimers()
        if (target < 1f || drawAlpha < 1f) fadeTo(1f, FADE_IN_MS)
        val task = Runnable { idleTask = null; onIdle() }
        idleTask = task
        scheduler.post(task, idleMs)
    }

    /**
     * Brings a hidden bar back when the screen it was hidden on is gone (the desktop, Recents or the
     * keyguard took over without a touch at the bottom edge). Called from the draw hook, so it only
     * acts once per hidden period.
     */
    fun revealIfNoLongerAllowed() {
        if (target >= 1f) return
        if (!mayHide(0L)) wake()
    }

    /** Drops all pending work and shows the bar at once; used when switching off and on retire. */
    fun reset() {
        cancelTimers()
        fader.cancel()
        val changed = drawAlpha != 1f
        drawAlpha = 1f
        target = 1f
        if (changed) repaint()
    }

    private fun onIdle() {
        // Ask what owns the screen right now instead of trusting an answer from before the idle
        // period, then decide once it had a moment to arrive. A probe that never answers keeps
        // the bar visible.
        val since = requestEvidence()
        val task = Runnable { decideTask = null; decide(since) }
        decideTask = task
        scheduler.post(task, EVIDENCE_WAIT_MS)
    }

    private fun decide(since: Long) {
        val fade = mayHide(since)
        onDecision(since, fade)
        if (fade) fadeTo(0f, FADE_OUT_MS)
    }

    private fun fadeTo(value: Float, durationMs: Long) {
        fader.cancel()
        target = value
        fader.start(drawAlpha, value, durationMs) { current ->
            drawAlpha = current
            repaint()
        }
    }

    private fun cancelTimers() {
        idleTask?.let(scheduler::remove)
        idleTask = null
        decideTask?.let(scheduler::remove)
        decideTask = null
    }

    companion object {
        const val IDLE_MS = 1_500L
        const val EVIDENCE_WAIT_MS = 250L
        const val FADE_OUT_MS = 350L
        const val FADE_IN_MS = 200L
    }
}

/** [GestureBarIdleController.Fader] on a main-thread [ValueAnimator]. */
internal class AnimatorFader : GestureBarIdleController.Fader {
    private var animator: ValueAnimator? = null

    override fun start(from: Float, to: Float, durationMs: Long, onValue: (Float) -> Unit) {
        cancel()
        if (from == to) { onValue(to); return }
        animator = ValueAnimator.ofFloat(from, to).apply {
            duration = durationMs
            interpolator = PathInterpolator(0.25f, 0.1f, 0.25f, 1f)
            addUpdateListener { onValue(it.animatedValue as Float) }
            start()
        }
    }

    override fun cancel() {
        animator?.cancel()
        animator = null
    }
}
