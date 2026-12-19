package com.takekazex.hypertweak.presentation.icon.duo

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.takekazex.hypertweak.presentation.icon.duo.DuoDrawable.Companion.CENTER

/** Static contours, varying signal level. The host drawable still takes precedence. */
internal object WifiGlyph {
    const val GLYPH_RESERVE = 0.30f

    /** Wi-Fi arcs are pixel-calibrated to the reference; the outer one is wider and thicker. */
    const val WIFI_OUTER_START_X = 10.2f
    const val WIFI_OUTER_END_X = 21.8f
    const val WIFI_OUTER_END_Y = 14.1f
    const val WIFI_OUTER_CONTROL_Y = 9.7f
    const val WIFI_OUTER_STROKE = 2.10f

    const val WIFI_INNER_START_X = 12.65f
    const val WIFI_INNER_END_X = 19.35f
    const val WIFI_INNER_END_Y = 16.65f
    const val WIFI_INNER_CONTROL_Y = 14.2f
    const val WIFI_INNER_STROKE = 1.95f

    const val MARK_TOP_Y = 18.2f
    const val MARK_BOTTOM_Y = 21.05f
    const val MARK_RADIUS = 1.82f


    private val outer = Path().apply {
        moveTo(WIFI_OUTER_START_X, WIFI_OUTER_END_Y)
        quadTo(CENTER, WIFI_OUTER_CONTROL_Y, WIFI_OUTER_END_X, WIFI_OUTER_END_Y)
    }
    private val inner = Path().apply {
        moveTo(WIFI_INNER_START_X, WIFI_INNER_END_Y)
        quadTo(CENTER, WIFI_INNER_CONTROL_Y, WIFI_INNER_END_X, WIFI_INNER_END_Y)
    }
    private val mark = Path().apply {
        moveTo(CENTER - MARK_RADIUS, MARK_TOP_Y + MARK_RADIUS * 0.30f)
        quadTo(CENTER, MARK_TOP_Y - MARK_RADIUS * 0.30f, CENTER + MARK_RADIUS, MARK_TOP_Y + MARK_RADIUS * 0.30f)
        quadTo(CENTER + MARK_RADIUS * 0.95f, MARK_TOP_Y + MARK_RADIUS * 0.95f, CENTER + MARK_RADIUS * 0.42f, MARK_BOTTOM_Y - MARK_RADIUS * 0.25f)
        quadTo(CENTER, MARK_BOTTOM_Y + MARK_RADIUS * 0.15f, CENTER - MARK_RADIUS * 0.42f, MARK_BOTTOM_Y - MARK_RADIUS * 0.25f)
        quadTo(CENTER - MARK_RADIUS * 0.95f, MARK_TOP_Y + MARK_RADIUS * 0.95f, CENTER - MARK_RADIUS, MARK_TOP_Y + MARK_RADIUS * 0.30f)
        close()
    }

    fun draw(canvas: Canvas, paint: Paint, level: Int, color: Int, opacity: Int) {
        val alpha = Color.alpha(color) * opacity / 255f
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = WIFI_OUTER_STROKE
        paint.alpha = (alpha * if (level >= 3) 1f else GLYPH_RESERVE).toInt()
        canvas.drawPath(outer, paint)
        paint.strokeWidth = WIFI_INNER_STROKE
        paint.alpha = (alpha * if (level >= 2) 1f else GLYPH_RESERVE).toInt()
        canvas.drawPath(inner, paint)
        paint.style = Paint.Style.FILL
        paint.alpha = (alpha * if (level >= 1) 1f else GLYPH_RESERVE).toInt()
        canvas.drawPath(mark, paint)
    }
}
