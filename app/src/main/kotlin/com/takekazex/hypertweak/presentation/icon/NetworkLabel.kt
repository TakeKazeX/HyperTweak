package com.takekazex.hypertweak.presentation.icon

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.takekazex.hypertweak.settings.contract.MobileTypeLabelStyle

/** A measured network label. Both runs share one baseline, including the small A in 5GA. */
internal class NetworkLabel(
    text: String,
    private val paint: Paint,
    small5Ga: Boolean,
    private val suffixPaint: Paint = Paint(),
    carrierCondensed: Boolean = false,
    carrierPlus: Boolean = false
) {
    private val base: String
    private val suffix: String
    private val advance: Float
    val width: Float

    init {
        val small = if (small5Ga) MobileTypeLabelStyle.small5GaParts(text) else null
        suffix = when {
            small != null -> small.suffixText
            carrierCondensed && (text == "4G+" || text == "5G+" || text == "5GA") -> text.drop(2)
            carrierPlus && text.endsWith("++") -> "++"
            else -> ""
        }
        base = small?.baseText ?: text.dropLast(suffix.length)
        advance = paint.measureText(base)
        width = if (suffix.isEmpty()) advance else {
            suffixPaint.set(paint)
            suffixPaint.textSize *= if (small != null) MobileTypeLabelStyle.SMALL_5GA_SUFFIX_SCALE else .7f
            advance + suffixPaint.measureText(suffix)
        }
    }

    fun ink(): RectF {
        val rect = Rect()
        paint.getTextBounds(base, 0, base.length, rect)
        return RectF(rect).apply {
            if (suffix.isNotEmpty()) {
                suffixPaint.getTextBounds(suffix, 0, suffix.length, rect)
                union(RectF(rect).apply { offset(advance, 0f) })
            }
        }
    }

    fun draw(canvas: Canvas, x: Float, baseline: Float) {
        canvas.drawText(base, x, baseline, paint)
        if (suffix.isNotEmpty()) {
            val offset = if (paint.textAlign == Paint.Align.RIGHT) -advance else advance
            canvas.drawText(suffix, x + offset, baseline, suffixPaint)
        }
    }
}
