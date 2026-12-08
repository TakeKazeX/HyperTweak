package com.takekazex.hypertweak.hook.rules.systemui.gesturebar

import org.junit.Assert.*
import org.junit.Test
import com.takekazex.hypertweak.hook.rules.systemui.gesturebar.GestureBarState.Action.*

/**
 * Gesture bar timing during the recent-tasks cycle: fade inside the application while the bar still
 * belongs to it, stop drawing the instant the platform takes the token back to display level, and
 * never restore alpha for a display that is still suppressed.
 */
class GestureBarStateTest {
    private val t0 = 1_000_000L

    @Test fun `the fade plays inside the application, before the token returns to the display`() {
        val state = GestureBarState()
        state.onAttachment(0, true, t0)
        // The delayed in-app fade is the only place the bar may animate out.
        assertEquals(FADE_OUT, state.onDeadline(0, state.deadlineFor(0), true))
        // Still suppressed: the session is not over, only the animation is.
        assertTrue(state.isSuppressed(0))
    }

    @Test fun `the transition end stops drawing at once, never fades at display level`() {
        val state = GestureBarState()
        state.onAttachment(0, true, t0)
        // Fading here flashes at the bottom of the screen, because the
        // platform has just restored its own copy at display level and fades that in.
        assertEquals(HIDE_NOW, state.onAttachment(0, false, t0 + 1_000))
        assertTrue(state.isSuppressed(0))
    }

    @Test fun `a cancelled swipe never hides anything`() {
        val state = GestureBarState()
        state.onAttachment(0, true, t0)
        assertEquals(NONE, state.onOverview(0, false, t0 + 300))
        assertEquals(NONE, state.onDeadline(0, state.deadlineFor(0), false))
        assertFalse(state.isSuppressed(0))
        assertFalse(state.isTracked(0))
    }

    @Test fun `the launcher report outranks a stale platform answer`() {
        // HYOS runs Recents in its Dart launcher, so ShellController.isOverviewVisible
        // kept answering "false" while the user was genuinely in Recents. Trusting that drew the
        // bar at the bottom of the screen.
        val state = GestureBarState()
        state.onAttachment(0, true, t0)
        state.onOverview(0, true, t0 + 100)
        state.onAttachment(0, false, t0 + 1_000)
        assertTrue(state.isSuppressed(0))
        // The platform claims Recents is gone, but the launcher said it is on screen.
        repeat(3) {
            assertEquals(NONE, state.onDeadline(0, state.deadlineFor(0), false))
            assertTrue(state.isSuppressed(0))
        }
        // The same stale answer must not let a finished transition reveal it either.
        assertEquals(NONE, state.onTransitionFinished(0, false))
        assertTrue(state.isSuppressed(0))
        // Only the launcher's own exit ends the session.
        assertEquals(NONE, state.onOverview(0, false, t0 + 9_000))
        assertEquals(SHOW, state.onTransitionFinished(0, false))
        assertFalse(state.isSuppressed(0))
    }

}
