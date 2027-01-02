package com.takekazex.hypertweak.hook.rules.backgesture.hooks.systemui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BackInputPumpTest {
    @Test
    public void watchdogStaysIdleWhenMainCatchesUpAndSuppressesInCallbackStall() {
        BackInputPump.StallWatchdog watchdog = new BackInputPump.StallWatchdog(350L, 50L);

        assertEquals(350L, watchdog.onEnqueued(1L, 1000L));
        // Additional enqueues while armed do not schedule extra timers.
        assertEquals(0L, watchdog.onEnqueued(2L, 1020L));
        // Main caught up -> go completely idle (zero background polling).
        assertEquals(BackInputPump.StallWatchdog.OUTCOME_IDLE,
                watchdog.onTimer(1350L, 2L, 2L, false));

        // Long gesture making forward progress re-arms for the remaining window instead of stalling.
        assertEquals(350L, watchdog.onEnqueued(3L, 2000L));
        assertEquals(0L, watchdog.onEnqueued(4L, 2300L));
        assertEquals(300L, watchdog.onTimer(2350L, 4L, 3L, false));

        // Main inside our own gesture callback must never self-cancel.
        assertEquals(350L, watchdog.onTimer(2650L, 4L, 3L, true));

        // External main-thread freeze (outside callback, no progress) declares stall.
        assertEquals(BackInputPump.StallWatchdog.OUTCOME_STALLED,
                watchdog.onTimer(3000L, 4L, 3L, false));
    }

    @Test
    public void edgeBandRejectsInteriorTouchesAndFailsOpenWhenEdgesOverlap() {
        BackInputPump.EdgeBand band = new BackInputPump.EdgeBand(1200f, 60f, 60f, 80f);
        assertTrue(band.mayBeEdge(0f));
        assertTrue(band.mayBeEdge(139.5f));
        assertFalse(band.mayBeEdge(140f));
        assertFalse(band.mayBeEdge(600f));
        assertFalse(band.mayBeEdge(1059.5f));
        assertTrue(band.mayBeEdge(1060f));
        assertTrue(band.mayBeEdge(1199f));

        // Narrow display where conservative margins overlap must always fail open.
        BackInputPump.EdgeBand narrow = new BackInputPump.EdgeBand(200f, 60f, 60f, 80f);
        assertTrue(narrow.mayBeEdge(100f));
    }
}
