package com.takekazex.hypertweak.presentation.controlcenter

import com.takekazex.hypertweak.presentation.controlcenter.ControlCenterGeometry.Span
import org.junit.Assert.assertEquals
import org.junit.Test

class ControlCenterGeometryTest {
    @Test fun extentsMatchHostRowDimens() {
        // control_center_universal_{1,2,4}_rows_size in values-sw340dp.
        assertEquals(71.5f, ControlCenterGeometry.extentDp(1), 0f)
        assertEquals(157f, ControlCenterGeometry.extentDp(2), 0f)
        assertEquals(328f, ControlCenterGeometry.extentDp(4), 0f)
    }

    @Test fun limitReachesTheCapsuleOfTheShortSide() {
        // Stock 1x2 slider, 2x1 card and 4x1 device center saturate at 35.75dp; a 2x2 media
        // player at 78.5dp. The whole-dp limit must not stop short of either.
        assertEquals(36, ControlCenterGeometry.sliderLimitDp(ControlCenterGeometry.capsuleRadiusDp(Span(1, 2))))
        assertEquals(36, ControlCenterGeometry.sliderLimitDp(ControlCenterGeometry.capsuleRadiusDp(Span(4, 1))))
        assertEquals(79, ControlCenterGeometry.sliderLimitDp(ControlCenterGeometry.capsuleRadiusDp(Span(2, 2))))
        assertEquals(34, ControlCenterGeometry.sliderLimitDp(ControlCenterGeometry.TILE_CAPSULE_RADIUS_DP))
    }
}
