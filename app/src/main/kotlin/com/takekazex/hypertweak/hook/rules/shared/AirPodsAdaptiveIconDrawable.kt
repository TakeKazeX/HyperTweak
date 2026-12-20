package com.takekazex.hypertweak.hook.rules.shared

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Renders the adaptive ANC button icon for Settings' AirPods card (`AncController`),
 * matching `closeanc_on.xml` / `closeanc_off.xml` (light and night) while using the
 * adaptive glyph geometry from MiLink's `headset_anc_adaptive_off/on` vector.
 */
internal class AirPodsAdaptiveIconDrawable(
    private val selected: Boolean,
    private val nightMode: Boolean,
) : Drawable() {

    private val viewportSize = if (selected && !nightMode) 162f else 130f
    private val center = viewportSize / 2f
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 8f
        color = COLOR_SELECTED_LIGHT
    }
    private val transformedGlyph = Path()
    private val matrix = Matrix()
    private var alphaOverride: Int = 255

    override fun getIntrinsicWidth(): Int = viewportSize.toInt()
    override fun getIntrinsicHeight(): Int = viewportSize.toInt()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val scaleX = b.width() / viewportSize
        val scaleY = b.height() / viewportSize
        val scale = minOf(scaleX, scaleY)
        val dx = b.left + (b.width() - viewportSize * scale) / 2f
        val dy = b.top + (b.height() - viewportSize * scale) / 2f

        val save = canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)

        // Circle background matching Settings plugin closeanc_on/closeanc_off vectors.
        fillPaint.color = when {
            selected && nightMode -> COLOR_SELECTED_NIGHT
            selected -> COLOR_SELECTED_LIGHT
            nightMode -> COLOR_BG_UNSELECTED_NIGHT
            else -> COLOR_BG_UNSELECTED_LIGHT
        }
        fillPaint.alpha = applyAlpha(fillPaint.alpha)
        canvas.drawCircle(center, center, CIRCLE_RADIUS, fillPaint)

        // Light selected state includes the outer ring from closeanc_on.xml.
        if (selected && !nightMode) {
            ringPaint.alpha = applyAlpha(255)
            canvas.drawCircle(center, center, OUTER_RING_RADIUS, ringPaint)
        }

        // Fit MiLink's adaptive silhouette + sparkles into the same visual box as closeanc icons.
        matrix.reset()
        matrix.postTranslate(-GLYPH_CENTER_X, -GLYPH_CENTER_Y)
        matrix.postScale(GLYPH_SCALE, GLYPH_SCALE)
        matrix.postTranslate(center, center - 1.5f)
        GLYPH_PATH.transform(matrix, transformedGlyph)

        fillPaint.color = when {
            selected -> COLOR_GLYPH_SELECTED
            nightMode -> COLOR_GLYPH_UNSELECTED_NIGHT
            else -> COLOR_GLYPH_UNSELECTED_LIGHT
        }
        fillPaint.alpha = applyAlpha(fillPaint.alpha)
        canvas.drawPath(transformedGlyph, fillPaint)

        canvas.restoreToCount(save)
    }

    private fun applyAlpha(base: Int): Int = (base * alphaOverride) / 255

    override fun setAlpha(alpha: Int) {
        alphaOverride = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        ringPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private const val CIRCLE_RADIUS = 65f
        private const val OUTER_RING_RADIUS = 77f

        private const val COLOR_SELECTED_LIGHT = 0xFF0D84FF.toInt()
        private const val COLOR_SELECTED_NIGHT = 0xFF0073DD.toInt()
        private const val COLOR_BG_UNSELECTED_LIGHT = 0xFFE8E8E8.toInt()
        private const val COLOR_BG_UNSELECTED_NIGHT = 0x26FFFFFF // #FFFFFF @ 0.15 alpha

        private const val COLOR_GLYPH_SELECTED = 0xFFFFFFFF.toInt()
        private const val COLOR_GLYPH_UNSELECTED_LIGHT = 0x990A0A0A.toInt() // #0A0A0A @ 0.60 alpha
        private const val COLOR_GLYPH_UNSELECTED_NIGHT = 0x99FFFFFF.toInt() // #FFFFFF @ 0.60 alpha

        private val GLYPH_PATH: Path by lazy(LazyThreadSafetyMode.PUBLICATION) { buildAdaptiveGlyphPath() }
        private val GLYPH_BOUNDS: RectF by lazy(LazyThreadSafetyMode.PUBLICATION) {
            RectF().also { GLYPH_PATH.computeBounds(it, true) }
        }
        private val GLYPH_CENTER_X: Float get() = GLYPH_BOUNDS.centerX()
        private val GLYPH_CENTER_Y: Float get() = GLYPH_BOUNDS.centerY()
        // Optical height ~60 in 130x130 viewport matches closeanc_off inner icon (38..92 x 31..93).
        private val GLYPH_SCALE: Float
            get() = 60f / GLYPH_BOUNDS.height().coerceAtLeast(1f)

        fun isNightMode(context: Context): Boolean =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

        /** Exact vector contours from MiLink `res/8Zb.xml` (headset_anc_adaptive_off). */
        private fun buildAdaptiveGlyphPath(): Path = Path().apply {
            // Shoulders / torso
            moveTo(22.999f, 25.874f)
            cubicTo(25.556f, 25.874f, 27.999f, 26.346f, 30.242f, 27.205f)
            cubicTo(30.598f, 27.342f, 30.776f, 27.41f, 31.069f, 27.592f)
            cubicTo(31.827f, 28.063f, 32.551f, 29.117f, 32.719f, 29.993f)
            cubicTo(32.784f, 30.331f, 32.784f, 30.621f, 32.784f, 31.2f)
            cubicTo(32.784f, 32.109f, 32.783f, 32.564f, 32.606f, 32.912f)
            cubicTo(32.451f, 33.217f, 32.202f, 33.465f, 31.897f, 33.621f)
            cubicTo(31.55f, 33.797f, 31.095f, 33.797f, 30.185f, 33.797f)
            lineTo(15.815f, 33.797f)
            cubicTo(14.906f, 33.797f, 14.452f, 33.797f, 14.104f, 33.621f)
            cubicTo(13.799f, 33.465f, 13.55f, 33.217f, 13.394f, 32.912f)
            cubicTo(13.218f, 32.564f, 13.218f, 32.109f, 13.218f, 31.2f)
            cubicTo(13.218f, 30.62f, 13.218f, 30.33f, 13.283f, 29.991f)
            cubicTo(13.451f, 29.115f, 14.175f, 28.063f, 14.933f, 27.592f)
            cubicTo(15.226f, 27.41f, 15.404f, 27.341f, 15.761f, 27.205f)
            cubicTo(18.002f, 26.345f, 20.444f, 25.874f, 22.999f, 25.874f)
            close()

            // Head
            moveTo(23.003f, 14.745f)
            cubicTo(25.608f, 14.745f, 27.72f, 16.857f, 27.72f, 19.462f)
            cubicTo(27.719f, 22.067f, 25.608f, 24.179f, 23.003f, 24.179f)
            cubicTo(20.398f, 24.179f, 18.286f, 22.067f, 18.285f, 19.462f)
            cubicTo(18.285f, 16.857f, 20.397f, 14.745f, 23.003f, 14.745f)
            close()

            // Large sparkle
            moveTo(31.887f, 12.644f)
            cubicTo(31.908f, 12.522f, 32.084f, 12.522f, 32.104f, 12.644f)
            cubicTo(32.369f, 14.281f, 33.637f, 15.573f, 35.269f, 15.868f)
            lineTo(35.374f, 15.887f)
            cubicTo(35.498f, 15.91f, 35.497f, 16.087f, 35.373f, 16.109f)
            lineTo(35.29f, 16.124f)
            cubicTo(33.648f, 16.41f, 32.368f, 17.707f, 32.104f, 19.353f)
            cubicTo(32.084f, 19.475f, 31.908f, 19.474f, 31.887f, 19.352f)
            cubicTo(31.602f, 17.706f, 30.315f, 16.409f, 28.67f, 16.119f)
            lineTo(28.618f, 16.11f)
            cubicTo(28.494f, 16.088f, 28.494f, 15.91f, 28.618f, 15.887f)
            lineTo(28.691f, 15.873f)
            cubicTo(30.326f, 15.574f, 31.602f, 14.281f, 31.887f, 12.644f)
            close()

            // Small sparkle
            moveTo(28.185f, 10.363f)
            cubicTo(28.198f, 10.294f, 28.296f, 10.293f, 28.308f, 10.362f)
            cubicTo(28.457f, 11.283f, 29.17f, 12.01f, 30.088f, 12.176f)
            lineTo(30.147f, 12.187f)
            cubicTo(30.217f, 12.2f, 30.217f, 12.299f, 30.147f, 12.311f)
            lineTo(30.101f, 12.32f)
            cubicTo(29.177f, 12.481f, 28.456f, 13.21f, 28.308f, 14.136f)
            cubicTo(28.296f, 14.205f, 28.198f, 14.204f, 28.185f, 14.136f)
            cubicTo(28.025f, 13.21f, 27.301f, 12.48f, 26.376f, 12.317f)
            lineTo(26.348f, 12.312f)
            cubicTo(26.278f, 12.3f, 26.277f, 12.199f, 26.347f, 12.186f)
            lineTo(26.389f, 12.179f)
            cubicTo(27.308f, 12.011f, 28.025f, 11.283f, 28.185f, 10.363f)
            close()
        }
    }
}
