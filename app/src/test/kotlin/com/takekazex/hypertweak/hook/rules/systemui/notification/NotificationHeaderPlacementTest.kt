package com.takekazex.hypertweak.hook.rules.systemui.notification

import com.takekazex.hypertweak.settings.contract.NotificationHeaderModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationHeaderPlacementTest {
    private fun visualLeft(widthFactor: Float, fraction: Float, progress: Float) = NotificationHeaderPlacement.clockX(
        startLeft = 60f, startWidth = 100f * widthFactor, restWidth = 340f * widthFactor,
        contentLeft = 40f, contentWidth = 1000f, fraction = fraction, progress = progress
    ).visualLeft

    @Test fun clockLeavesTheStatusBarAndLandsAlignedWithoutJumpingWhenTheHostSwapsWeights() {
        for (alignment in listOf(NotificationHeaderModel.ALIGN_CENTER, NotificationHeaderModel.ALIGN_END)) {
            val fraction = NotificationHeaderPlacement.anchorFraction(alignment, rtl = false)
            assertEquals(60f, visualLeft(1f, fraction, 0f), 0.01f)
            assertEquals(40f + 1000f * fraction, visualLeft(1f, fraction, 1f) + 340f * fraction, 0.01f)
            // A weight 2% narrower, swapped a third of the way in, moves the edge by under 3 px.
            assertTrue(visualLeft(0.98f, fraction, 1 / 3f) - visualLeft(1f, fraction, 1 / 3f) < 3f)
        }
    }

    private val stock = NotificationHeaderPlacement.Rows(
        clockBaseline = 273f, clockInkHeight = 104f, clockDescentGrowth = 0f,
        dateTop = 294f, dateBottom = 345f, dateBaseline = 333f, showTime = true, showDate = true
    )

    @Test fun rowsStackAboveTheHostBottomRowAndGrowDownOnlyWhenTheyRunOutOfRoom() {
        val roomy = NotificationHeaderPlacement.rest(stock, dateAboveTime = true, safeTop = 120f, gap = 18f)
        assertEquals(0f, roomy.extraHeight, 0f)
        assertEquals(stock.dateBaseline, stock.clockBaseline + roomy.clockShift, 0.01f)

        val tall = NotificationHeaderPlacement.rest(
            stock.copy(clockInkHeight = 208f), dateAboveTime = true, safeTop = 120f, gap = 18f
        )
        assertTrue(tall.extraHeight > 0f)
        assertEquals(120f, stock.dateTop + tall.dateShift, 0.01f)
        val clockInkTop = stock.clockBaseline + tall.clockShift - 208f
        assertEquals(18f, clockInkTop - (stock.dateBottom + tall.dateShift), 0.01f)
    }
}
