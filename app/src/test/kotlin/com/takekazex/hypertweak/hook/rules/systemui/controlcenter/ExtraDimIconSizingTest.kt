package com.takekazex.hypertweak.hook.rules.systemui.controlcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExtraDimIconSizingTest {
    @Test
    fun `scales compact reduce_brightness AVD on default and sw304dp tiles`() {
        // Default density tile: 68dp = 204px, 34dp = 102px, 30dp = 90px, 24dp intrinsic = 72px.
        assertEquals(
            90,
            ExtraDimIconSizing.targetSizePx(
                spec = "reduce_brightness",
                isAnimatedVector = true,
                intrinsicWidthPx = 72,
                tileSizePx = 204f,
                customVectorSizePx = 102f,
                customBitmapSizePx = 90f,
            ),
        )
        // sw304dp tile: 54.4dp = 163.2px, 27.2dp = 81.6px, 24dp = 72px, 24dp intrinsic = 72px.
        assertEquals(
            72,
            ExtraDimIconSizing.targetSizePx(
                spec = "reduce_brightness",
                isAnimatedVector = true,
                intrinsicWidthPx = 72,
                tileSizePx = 163.2f,
                customVectorSizePx = 81.6f,
                customBitmapSizePx = 72f,
            ),
        )
        // Card icon view (customBitmapSizePx = 0f): 71.5dp = 214.5px, 34dp = 102px -> 30dp = 90px.
        assertEquals(
            90,
            ExtraDimIconSizing.targetSizePx(
                spec = "reduce_brightness",
                isAnimatedVector = true,
                intrinsicWidthPx = 72,
                tileSizePx = 214.5f,
                customVectorSizePx = 102f,
            ),
        )
    }

    @Test
    fun `leaves non-target specs, non-AVDs, and padded OTA AVDs untouched`() {
        assertNull(
            ExtraDimIconSizing.targetSizePx(
                spec = "flashlight",
                isAnimatedVector = true,
                intrinsicWidthPx = 72,
                tileSizePx = 204f,
                customVectorSizePx = 102f,
                customBitmapSizePx = 90f,
            ),
        )
        assertNull(
            ExtraDimIconSizing.targetSizePx(
                spec = "reduce_brightness",
                isAnimatedVector = false,
                intrinsicWidthPx = 72,
                tileSizePx = 204f,
                customVectorSizePx = 102f,
                customBitmapSizePx = 90f,
            ),
        )
        // Padded 48dp (144px) or 204dp (612px) OTA AVD hands back to native full-tile sizing.
        assertNull(
            ExtraDimIconSizing.targetSizePx(
                spec = "reduce_brightness",
                isAnimatedVector = true,
                intrinsicWidthPx = 144,
                tileSizePx = 204f,
                customVectorSizePx = 102f,
                customBitmapSizePx = 90f,
            ),
        )
        assertNull(
            ExtraDimIconSizing.targetSizePx(
                spec = "reduce_brightness",
                isAnimatedVector = true,
                intrinsicWidthPx = 612,
                tileSizePx = 204f,
                customVectorSizePx = 102f,
                customBitmapSizePx = 90f,
            ),
        )
    }
}
