package com.takekazex.hypertweak.hook.rules.systemui.island

import com.takekazex.hypertweak.hook.rules.systemui.island.model.IslandOrientation
import com.takekazex.hypertweak.hook.rules.systemui.island.model.IslandScene
import com.takekazex.hypertweak.hook.rules.systemui.island.model.LayoutFlags
import com.takekazex.hypertweak.hook.rules.systemui.island.model.MeasureContext
import com.takekazex.hypertweak.hook.rules.systemui.island.model.MeasurementRender
import com.takekazex.hypertweak.hook.rules.systemui.island.model.NativeMeasureResult
import com.takekazex.hypertweak.hook.rules.systemui.island.model.SafeInsets
import com.takekazex.hypertweak.hook.rules.systemui.island.policy.layout.IslandContentSize
import com.takekazex.hypertweak.hook.rules.systemui.island.policy.layout.IslandLayoutPolicy
import com.takekazex.hypertweak.hook.rules.systemui.island.policy.layout.TemplateSeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandLayoutPolicyTest {
    private val big = Any()
    private val primary = Any()
    private val extra = Any()
    private val keys = mapOf<Any, String>(big to "big", primary to "small", extra to "extra")
    private val widths = mapOf<Any, Int>(primary to 80, extra to 70)
    private val seats = mapOf<Any, Boolean>(primary to false, extra to true)
    private val nativeResult = NativeMeasureResult(
        bigWidth = 280, bigWidthWithSmall = 350, bigXWithSmall = 400, marginWidth = 7,
    )

    private fun scene(
        width: Int = 1200,
        height: Int = 900,
        orientation: IslandOrientation = IslandOrientation.PORTRAIT,
        cutout: Int = 100,
        maxWidth: Int = 600,
    ) = IslandScene(width, height, clockWidth = 100, batteryWidth = 100, gap = 10,
        cutoutWidth = cutout, maxWidth = maxWidth, safe = SafeInsets.NONE, orientation = orientation)

    private fun context(
        scene: IslandScene,
        flags: LayoutFlags,
        contentSizes: Map<Any, IslandContentSize> = mapOf(big to IslandContentSize(100, 100)),
        extras: List<Any> = emptyList(),
        displayOrder: List<String> = emptyList(),
        nativeMusicRight: Boolean = false,
    ) = MeasureContext(
        scene = scene,
        big = big,
        primary = primary,
        stagedExtras = extras,
        contentSizes = contentSizes,
        nativeSmallWidth = { view -> widths[view] ?: 0 },
        keyOf = keys::get,
        seatLeft = seats::get,
        displayOrder = displayOrder,
        flags = flags,
        minBigWidth = 200,
        nativeResult = nativeResult,
        nativeMusicRight = nativeMusicRight,
    )

    private fun flags(
        full: Boolean = false,
        more: Boolean = false,
        portrait: Boolean = false,
    ) = LayoutFlags(landscapeFull = full, landscapeMore = more, portraitCompact = portrait,
        rowMode = full || more, summarySwipe = true)

    @Test fun `opposite media width never becomes the left timer spacing`() {
        val input = context(scene(cutout = 72), flags(portrait = true),
            contentSizes = mapOf(big to IslandContentSize(93, 131)), extras = listOf(extra))
        for (mediaWidth in listOf(102, 180, 240)) {
            val outcome = IslandLayoutPolicy.measure(input.copy(nativeSmallWidth = {
                if (it === primary) mediaWidth else 102
            }))
            val layout = checkNotNull(outcome.layout)
            assertEquals(471, layout.bigX)
            assertEquals(359, layout.leftX)
            assertEquals(777, layout.rightX)
            assertEquals(10, layout.bigX - layout.leftX - 102)
        }
        val mediaExpanded = IslandLayoutPolicy.measure(input.copy(primary = null,
            nativeSmallWidth = { 102 }))
        assertEquals(359, checkNotNull(mediaExpanded.layout).leftX)
    }

    @Test fun `portrait compact layout keeps the camera seat and leaves the main lease to the compact owner`() {
        val outcome = IslandLayoutPolicy.measure(context(
            scene(), flags(portrait = true),
            contentSizes = mapOf(big to IslandContentSize(200, 200)),
            extras = listOf(extra),
        ))
        val layout = checkNotNull(outcome.layout)
        assertEquals(350, layout.bigX)
        assertEquals(500, layout.bigWidth)
        assertEquals(270, layout.leftX)
        assertEquals(860, layout.rightX)
        assertEquals(IslandContentSize(200, 200), outcome.portraitContent)
        assertTrue(outcome.fullFrames.isEmpty())
        assertEquals(listOf(extra), outcome.stagedExtras)
        assertTrue(outcome.templateRequests.isEmpty())

        val applied = IslandLayoutPolicy.render(outcome, big, big, isSummary = true,
            nativeMarginWidth = 9, nativeCutoutWidth = 100)
        val geometry = (applied as MeasurementRender.Apply).geometry
        assertEquals(500, geometry.width)
        assertEquals(200, geometry.left)
        assertEquals(200, geometry.right)
        assertEquals(350, geometry.x)
        assertEquals(9, geometry.margin)
        assertEquals(MeasurementRender.Skip, IslandLayoutPolicy.render(outcome, extra, big,
            isSummary = true, nativeMarginWidth = 9, nativeCutoutWidth = 100))
    }

    @Test fun `landscape full row publishes every full frame and releases the camera seat`() {
        val outcome = IslandLayoutPolicy.measure(context(
            scene(orientation = IslandOrientation.LANDSCAPE, cutout = 0),
            flags(full = true),
            contentSizes = mapOf(
                big to IslandContentSize(100, 100),
                primary to IslandContentSize(40, 40),
                extra to IslandContentSize(35, 35),
            ),
            extras = listOf(extra),
        ))
        val layout = checkNotNull(outcome.layout)
        assertTrue(layout.full)
        assertEquals(listOf("extra", "big", "small"), outcome.displayOrder)
        assertEquals(setOf(big, primary, extra), outcome.fullFrames.keys)
        assertTrue(outcome.fullFrames.values.all { it.full })
        assertEquals(3, outcome.templateRequests.size)
        assertTrue(outcome.templateRequests.all { it.mode == TemplateSeatMode.CAMERA_RELEASING })
        val frame = checkNotNull(outcome.fullFrames[extra])
        val geometry = (IslandLayoutPolicy.render(outcome, extra, big, isSummary = true,
            nativeMarginWidth = 9, nativeCutoutWidth = 0) as MeasurementRender.Apply).geometry
        assertEquals(frame.x, geometry.x)
        assertEquals(frame.width, geometry.width)
        assertEquals(0, geometry.margin)
    }

    @Test fun `oversized row falls back to the native two-slot compact layout`() {
        val outcome = IslandLayoutPolicy.measure(context(
            scene(width = 600, orientation = IslandOrientation.LANDSCAPE, cutout = 0),
            flags(full = true),
            contentSizes = mapOf(big to IslandContentSize(150, 150)),
            extras = listOf(extra),
        ))
        val layout = checkNotNull(outcome.layout)
        assertTrue(!layout.full)
        assertEquals(220, layout.bigWidth)
        assertEquals(listOf(extra), outcome.stagedExtras)
        assertTrue(outcome.fullFrames.isEmpty())
        assertTrue(outcome.templateRequests.isEmpty())
    }

}
