package com.takekazex.hypertweak.presentation.icon

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import com.takekazex.hypertweak.settings.contract.NetworkSpeedArrow
import kotlin.math.ceil

/** Direction arrow sized from [textSize]; [color] and [idle] are read on every draw. */
internal class NetworkSpeedArrowDrawable(
    private val style: NetworkSpeedArrow,
    private val up: Boolean,
    private val textSize: Float,
    private val color: () -> Int,
    private val idle: () -> Boolean,
) : Drawable() {
    private val width = textSize * WIDTH
    private val height = textSize * HEIGHT
    private val line = textSize * STROKE
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = line
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    /** Pointing up, inset by half a stroke so outlines stay inside the bounds. */
    private val path = Path().apply {
        val inset = line / 2f
        val left = inset
        val right = width - inset
        val center = width / 2f
        when (style) {
            NetworkSpeedArrow.LINE -> {
                val top = inset
                val wing = center - left
                moveTo(center, height - inset)
                lineTo(center, top)
                moveTo(left, top + wing)
                lineTo(center, top)
                lineTo(right, top + wing)
            }
            NetworkSpeedArrow.TRIANGLE, NetworkSpeedArrow.TRIANGLE_IDLE_OUTLINE -> {
                val half = (right - left) * TRIANGLE_ASPECT / 2f
                moveTo(center, height / 2f - half)
                lineTo(right, height / 2f + half)
                lineTo(left, height / 2f + half)
                close()
            }
            NetworkSpeedArrow.CHEVRON -> {
                val half = (right - left) / 4f
                moveTo(left, height / 2f + half)
                lineTo(center, height / 2f - half)
                lineTo(right, height / 2f + half)
            }
            NetworkSpeedArrow.NONE -> Unit
        }
    }

    override fun getIntrinsicWidth() = ceil(width).toInt()
    override fun getIntrinsicHeight() = ceil(height).toInt()

    override fun draw(canvas: Canvas) {
        paint.color = color()
        paint.style = when (style) {
            NetworkSpeedArrow.TRIANGLE -> Paint.Style.FILL_AND_STROKE
            NetworkSpeedArrow.TRIANGLE_IDLE_OUTLINE -> if (idle()) Paint.Style.STROKE else Paint.Style.FILL_AND_STROKE
            else -> Paint.Style.STROKE
        }
        val saved = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        if (!up) canvas.scale(1f, -1f, 0f, height / 2f)
        canvas.drawPath(path, paint)
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        const val WIDTH = 0.6f
        const val HEIGHT = 0.72f
        const val STROKE = 0.1f
        const val TRIANGLE_ASPECT = 0.86f
    }
}
