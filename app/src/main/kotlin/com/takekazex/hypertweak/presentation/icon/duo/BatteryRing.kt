package com.takekazex.hypertweak.presentation.icon.duo

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.takekazex.hypertweak.presentation.icon.duo.DuoDrawable.Companion.CENTER
import com.takekazex.hypertweak.presentation.icon.duo.DuoDrawable.Companion.TRACK_RADIUS
import com.takekazex.hypertweak.presentation.icon.duo.DuoDrawable.Companion.TRACK_STROKE
import com.takekazex.hypertweak.presentation.icon.duo.DuoDrawable.Companion.TRACK_RESERVE
import com.takekazex.hypertweak.presentation.icon.duo.DuoDrawable.Companion.TRACK_START
import com.takekazex.hypertweak.presentation.icon.duo.DuoDrawable.Companion.TRACK_SWEEP

internal class BatteryRing {
    private val track = RectF(CENTER - TRACK_RADIUS, CENTER - TRACK_RADIUS, CENTER + TRACK_RADIUS, CENTER + TRACK_RADIUS)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = TRACK_STROKE
        strokeCap = Paint.Cap.ROUND
    }

    fun draw(canvas: Canvas, battery: DuoBattery, top: DuoTopGeometry.Header?, foreground: Int, opacity: Int,
             topGapProgress: Float, topGapEndHalfDegrees: Float?) {
        val gap = if (top == null || topGapProgress >= 1f && topGapEndHalfDegrees == null) null else {
            val p = topGapProgress.coerceIn(0f, 1f)
            top.halfGapDegrees * (1f - p) + (topGapEndHalfDegrees ?: 0f) * p
        }
        paint.color = foreground
        paint.alpha = (Color.alpha(foreground) * opacity / 255f * TRACK_RESERVE).toInt()
        drawTrackArcs(canvas, 1f, gap)
        val percent = battery.percent.coerceIn(0, 100)
        if (percent == 0) return
        paint.color = when (battery.tone) {
            BatteryTone.PERFORMANCE -> battery.performanceColor ?: foreground
            BatteryTone.NORMAL -> foreground
            BatteryTone.CHARGING -> Color.rgb(48, 209, 88)
            BatteryTone.LOW -> Color.rgb(255, 69, 58)
            BatteryTone.POWER_SAVE -> Color.rgb(255, 204, 0)
        }
        paint.alpha = Color.alpha(paint.color) * opacity / 255
        drawTrackArcs(canvas, percent / 100f, gap)
    }

    private fun drawTrackArcs(canvas: Canvas, fraction: Float, halfGap: Float?) {
        if (halfGap == null) {
            canvas.drawArc(track, TRACK_START, TRACK_SWEEP * fraction, false, paint)
            return
        }
        val halfSweep = 270f - halfGap - TRACK_START
        val sweep = halfSweep * 2f * fraction
        canvas.drawArc(track, TRACK_START, minOf(sweep, halfSweep), false, paint)
        if (sweep > halfSweep) {
            canvas.drawArc(track, 270f + halfGap, sweep - halfSweep, false, paint)
        }
    }
}
