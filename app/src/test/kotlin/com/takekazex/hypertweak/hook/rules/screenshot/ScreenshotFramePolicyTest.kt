package com.takekazex.hypertweak.hook.rules.screenshot

import org.junit.Assert.*
import org.junit.Test

class ScreenshotFramePolicyTest {
    @Test fun `only complete primary display portrait capture is eligible`() {
        assertTrue(ScreenshotFramePolicy.eligible(1, 0, 1200, 2608, 1200, 2608))
        assertFalse(ScreenshotFramePolicy.eligible(3, 0, 1200, 2608, 1200, 2608))
        assertFalse(ScreenshotFramePolicy.eligible(1, 1, 1200, 2608, 1200, 2608))
        assertFalse(ScreenshotFramePolicy.eligible(1, 0, 600, 1304, 1200, 2608))
        assertFalse(ScreenshotFramePolicy.eligible(1, 0, 1200, 9000, 1200, 2608))
        assertFalse(ScreenshotFramePolicy.eligible(1, 0, 2608, 1200, 2608, 1200))
        assertFalse(ScreenshotFramePolicy.eligible(1, 0, 1200, 2608, 2608, 1200))
    }

    @Test fun `material can scale a screenshot but cannot distort another aspect ratio`() {
        assertTrue(ScreenshotFramePolicy.matchesMaterial(1200, 2608, 1200f, 2608f))
        assertTrue(ScreenshotFramePolicy.matchesMaterial(900, 1956, 1200f, 2608f))
        assertFalse(ScreenshotFramePolicy.matchesMaterial(1286, 2689, 1200f, 2608f))
        assertFalse(ScreenshotFramePolicy.matchesMaterial(1200, 2608, 1200f, Float.NaN))
        assertFalse(ScreenshotFramePolicy.matchesMaterial(1200, 2608, 0f, 0f))
    }

}
