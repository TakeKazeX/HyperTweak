package com.takekazex.hypertweak.presentation.controlcenter

import com.takekazex.hypertweak.presentation.controlcenter.ControlCenterGeometry.Span
import org.junit.Assert.assertEquals
import org.junit.Test

class ControlCenterGeometryTest {
    @Test fun limitReachesTheCapsuleOfTheShortSide() {
        // Stock 1x2 slider, 2x1 card and 4x1 device center saturate at 35.75dp; a 2x2 media
        // player at 78.5dp. The whole-dp limit must not stop short of either.
        assertEquals(36, ControlCenterGeometry.sliderLimitDp(ControlCenterGeometry.capsuleRadiusDp(Span(1, 2))))
        assertEquals(36, ControlCenterGeometry.sliderLimitDp(ControlCenterGeometry.capsuleRadiusDp(Span(4, 1))))
        assertEquals(79, ControlCenterGeometry.sliderLimitDp(ControlCenterGeometry.capsuleRadiusDp(Span(2, 2))))
        assertEquals(34, ControlCenterGeometry.sliderLimitDp(ControlCenterGeometry.TILE_CAPSULE_RADIUS_DP))
    }
}
