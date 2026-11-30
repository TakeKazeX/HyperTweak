package com.takekazex.hypertweak.hook.rules.systemui.gesturebar

import com.takekazex.hypertweak.hook.rules.systemui.TestGestureScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureBarIdleControllerTest {
    /** Jumps straight to the end value, which is what the draw hook would see after the fade. */
    private class InstantFader : GestureBarIdleController.Fader {
        var cancels = 0
        override fun start(from: Float, to: Float, durationMs: Long, onValue: (Float) -> Unit) = onValue(to)
        override fun cancel() { cancels++ }
    }

    private val scheduler = TestGestureScheduler()
    private var allowed = true
    private var evidenceAskedAt = -1L
    private var lastSince = -1L
    private var repaints = 0
    private val idle = GestureBarIdleController(
        scheduler = scheduler,
        fader = InstantFader(),
        requestEvidence = { scheduler.time.also { evidenceAskedAt = it } },
        mayHide = { since -> lastSince = since; allowed },
        repaint = { repaints++ },
        idleMs = 3000L
    )

    /** Idle deadline, then the evidence wait. */
    private fun runIdlePeriod() {
        scheduler.runNext()
        scheduler.runNext()
    }

    @Test fun `bar fades out after the idle period and a bottom touch brings it back`() {
        idle.wake()
        assertEquals(3000L, scheduler.tasks.values.single())
        runIdlePeriod()
        assertEquals(0f, idle.drawAlpha)
        // The decision uses evidence requested when the idle period ended, not an older answer.
        assertEquals(evidenceAskedAt, lastSince)

        idle.wake()
        assertEquals(1f, idle.drawAlpha)
        assertEquals(1, scheduler.tasks.size)
    }

    @Test fun `each wake restarts the countdown instead of stacking timers`() {
        idle.wake()
        idle.wake()
        idle.wake()
        assertEquals(1, scheduler.tasks.size)
        assertEquals(1f, idle.drawAlpha)
    }

    @Test fun `desktop, recents, keyguard or missing evidence keep the bar visible`() {
        allowed = false
        idle.wake()
        runIdlePeriod()
        assertEquals(1f, idle.drawAlpha)
        assertTrue(scheduler.tasks.isEmpty())
    }

    @Test fun `a hidden bar comes back once the screen is no longer an application`() {
        idle.wake()
        runIdlePeriod()
        assertEquals(0f, idle.target)
        // Going home or into Recents without touching the bottom edge.
        allowed = false
        idle.revealIfNoLongerAllowed()
        assertEquals(1f, idle.drawAlpha)
        assertEquals(1f, idle.target)
        // And the next countdown starts so a later app can hide it again.
        assertEquals(1, scheduler.tasks.size)
    }

    @Test fun `reveal check does nothing while the bar is visible`() {
        allowed = false
        idle.revealIfNoLongerAllowed()
        assertTrue(scheduler.tasks.isEmpty())
    }

    @Test fun `reset shows the bar immediately and drops pending work`() {
        idle.wake()
        runIdlePeriod()
        val before = repaints
        idle.reset()
        assertEquals(1f, idle.drawAlpha)
        assertEquals(1f, idle.target)
        assertTrue(scheduler.tasks.isEmpty())
        assertTrue(repaints > before)
        // Resetting a visible bar costs no repaint.
        val visible = repaints
        idle.reset()
        assertEquals(visible, repaints)
    }

    @Test fun `policy fails closed on every missing condition`() {
        val ok = GestureBarIdleInputs(
            enabled = true, hideEverywhere = false, touchObserverAttached = true,
            evidenceFresh = true, launcherHome = false, overviewOrSession = false,
            keyguardLocked = false
        )
        assertTrue(GestureBarIdlePolicy.mayHide(ok))
        assertFalse(GestureBarIdlePolicy.mayHide(ok.copy(enabled = false)))
        assertFalse(GestureBarIdlePolicy.mayHide(ok.copy(hideEverywhere = true)))
        assertFalse(GestureBarIdlePolicy.mayHide(ok.copy(touchObserverAttached = false)))
        assertFalse(GestureBarIdlePolicy.mayHide(ok.copy(evidenceFresh = false)))
        assertFalse(GestureBarIdlePolicy.mayHide(ok.copy(launcherHome = true)))
        assertFalse(GestureBarIdlePolicy.mayHide(ok.copy(overviewOrSession = true)))
        assertFalse(GestureBarIdlePolicy.mayHide(ok.copy(keyguardLocked = true)))
    }

    @Test fun `only touches that start inside the bottom band reveal the bar`() {
        assertTrue(GestureBarIdlePolicy.inBottomZone(2700f, 2650f))
        assertTrue(GestureBarIdlePolicy.inBottomZone(2650f, 2650f))
        assertFalse(GestureBarIdlePolicy.inBottomZone(2600f, 2650f))
        assertFalse(GestureBarIdlePolicy.inBottomZone(2700f, Float.MAX_VALUE))
    }
}
