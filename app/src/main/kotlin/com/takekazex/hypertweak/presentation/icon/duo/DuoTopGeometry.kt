package com.takekazex.hypertweak.presentation.icon.duo

import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot

/** A round stroke cap may approach the glyph until its clearance circle touches the ink. */
internal object DuoTopGeometry {
    val BOLT_WIDTH get() = DuoGlyphs.boltInk.width()
    const val BOLT_HEIGHT = DuoGlyphs.BOLT_HEIGHT
    const val NUMBER_BOLT_GAP = .83f
    data class Header(val number: Boolean, val bolt: Boolean, val numberWidth: Float,
                      val scale: Float, val width: Float, val height: Float,
                      val halfGapDegrees: Float, val centerY: Float) {
        val rawWidth get() = width / scale
    }

    fun showsBolt(percent: Int, number: Boolean, charging: Boolean) = charging && (!number || percent < 100)

    /** [points] is `Path.approximate` output of the header ink; it depends on the glyphs, never on [sizes]. */
    fun measure(points: FloatArray, numberWidth: Float, numberHeight: Float, bolt: Boolean, sizes: DuoSizes): Header {
        val number = numberWidth > 0f
        val width = numberWidth + (if (bolt) BOLT_WIDTH else 0f) + (if (number && bolt) NUMBER_BOLT_GAP else 0f)
        val tallest = maxOf(numberHeight, if (bolt) BOLT_HEIGHT else 0f)
        val scale = minOf(sizes.percent, 13f / tallest)
        val halfHeight = tallest * scale / 2f
        val offset = ((if (number) 16.5f else 18f) * sizes.ring).coerceIn(10f + halfHeight, DuoScene.MID - halfHeight)
        val radius = DuoDrawable.TRACK_RADIUS * sizes.ring
        val clearance = DuoDrawable.TRACK_STROKE * sizes.ring / 2f + 1.1f
        var angle = 0f
        for (i in points.indices step 3) {
            val x = kotlin.math.abs(points[i + 1] * scale)
            val y = offset - points[i + 2] * scale
            val distance = hypot(x, y)
            val cosine = (radius * radius + distance * distance - clearance * clearance) / (2 * radius * distance)
            if (cosine < 1f) angle = maxOf(angle, atan2(x, y) + acos(cosine))
        }
        return Header(number, bolt, numberWidth, scale, width * scale,
            (if (number) numberHeight else BOLT_HEIGHT) * scale,
            Math.toDegrees(angle.toDouble()).toFloat(), DuoScene.MID - offset)
    }
}
