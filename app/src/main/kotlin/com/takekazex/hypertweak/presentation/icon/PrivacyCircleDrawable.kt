package com.takekazex.hypertweak.presentation.icon

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import kotlin.math.roundToInt

internal class PrivacyCircleDrawable(private val glyph: Drawable, color: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), minOf(b.width(), b.height()) / 2f, paint)
        val inset = (minOf(b.width(), b.height()) * .23f).roundToInt()
        glyph.setBounds(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        glyph.draw(canvas)
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha; glyph.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { glyph.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
