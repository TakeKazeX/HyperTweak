package com.takekazex.hypertweak.presentation.icon.duo

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.withSave
import kotlin.math.asin
import kotlin.math.sin

/**
 * Duo artwork drawn from plain geometry, sized to ink boxes measured on the iPhone Duo layout.
 * Paths are frame-centred with y down; only the composed run is translated.
 */
internal object DuoGlyphs {
    const val BOLT_HEIGHT = 9.92f
    private const val LARGE_BOLT_SCALE = 1.713f
    const val HEAVY = 700
    const val SEMIBOLD = 560

    val bolt by lazy { boltPath(BOLT_HEIGHT) }
    val boltInk by lazy { RectF().also { bolt.computeBounds(it, true) } }
    val expandedBolt by lazy { boltPath(BOLT_HEIGHT * LARGE_BOLT_SCALE) }
    /** Ink of the large bolt around its symbol-frame origin, which is what gets centered in the ring. */
    val expandedBoltInk by lazy { RectF().also { expandedBolt.computeBounds(it, true) } }
    val airplane by lazy { airplanePath() }
    val battery by lazy { batteryPath() }
    /** Centre to outer arc. The dual-line layout uses the 15 pt symbol, a uniform 15/16 of the 16 pt one. */
    val wifi by lazy { wifiLayers(1f) }
    val smallWifi by lazy { wifiLayers(15f / 16f) }

    /** MiSans Rounded from the system font map; an unknown family name resolves to the default sans. */
    private val rounded: Typeface by lazy { Typeface.create("miclock-misans-rounded-sc", Typeface.NORMAL) }
    /** SF Rounded cap height per em; runs are sized so their digits keep the measured Duo ink height. */
    private const val CAP_HEIGHT_EM = .7046f

    /**
     * A text run as a path, so the ring cutout can follow the actual ink.
     * [pointSize] is the iOS size the run replaces; [weight] is a MiSans `wght` axis value.
     */
    class Run(weight: Int, pointSize: Float) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = rounded
            fontVariationSettings = "'wght' $weight"
            textSize = REFERENCE_SIZE
            val seven = RectF()
            Path().also { getTextPath("7", 0, 1, 0f, 0f, it) }.computeBounds(seven, true)
            textSize = REFERENCE_SIZE * pointSize * CAP_HEIGHT_EM / seven.height()
        }
        val ink = Path()
        val bounds = RectF()
        /** Ink centre relative to the baseline before the run is recentred; negative is above. */
        var baselineCenterY = 0f
            private set
        private var last: String? = null
        fun set(text: String) {
            if (last == text) return
            paint.getTextPath(text, 0, text.length, 0f, 0f, ink)
            ink.computeBounds(bounds, true)
            baselineCenterY = bounds.centerY()
            ink.offset(-bounds.centerX(), -bounds.centerY())
            bounds.offset(-bounds.centerX(), -bounds.centerY())
            last = text
        }

        private companion object { const val REFERENCE_SIZE = 100f }
    }

    fun draw(canvas: Canvas, paint: Paint, path: Path, x: Float, y: Float, scale: Float,
             tint: Int, alpha: Int) = canvas.withSave {
        translate(x, y)
        scale(scale, scale)
        paint.style = Paint.Style.FILL
        paint.color = tint
        paint.alpha = Color.alpha(tint) * alpha / 255
        drawPath(path, paint)
    }

    // ---- geometry ----------------------------------------------------------------------------

    /** Outline of [source] after [effect] or a stroke, as a fill path. */
    private fun fill(source: Path, configure: Paint.() -> Unit): Path =
        Path().also { Paint(Paint.ANTI_ALIAS_FLAG).apply(configure).getFillPath(source, it) }

    private fun roundCorners(source: Path, radius: Float) = fill(source) {
        style = Paint.Style.FILL
        pathEffect = CornerPathEffect(radius)
    }

    /** Scales [path] uniformly to [height] and moves its ink centre to ([cx], [cy]). */
    private fun fit(path: Path, height: Float, cx: Float, cy: Float): Path {
        val bounds = RectF().also { path.computeBounds(it, true) }
        val scale = height / bounds.height()
        path.transform(Matrix().apply {
            setTranslate(-bounds.centerX(), -bounds.centerY())
            postScale(scale, scale)
            postTranslate(cx, cy)
        })
        return path
    }

    private fun polygon(vararg xy: Float) = Path().apply {
        moveTo(xy[0], xy[1])
        for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1])
        close()
    }

    /** A point-symmetric bolt with softened tips; its outline is drawn in the 6.4 × 9.92 small box. */
    private fun boltPath(height: Float): Path {
        val outline = polygon(
            .9f, -4.96f, -3.2f, .75f, -.15f, .75f,
            -.9f, 4.96f, 3.2f, -.75f, .15f, -.75f)
        return fit(roundCorners(outline, .45f), height, 0f, 0f)
    }

    /** Body with a strong corner radius and a terminal nub, in the expanded battery's measured box. */
    private fun batteryPath() = Path().apply {
        addRoundRect(-8.67f, -4.65f, 7.75f, 4.65f, 3.2f, 3.2f, Path.Direction.CW)
        addRoundRect(8.55f, -1.6f, 9.91f, 1.6f, .68f, .68f, Path.Direction.CW)
    }

    /** Right-facing airliner: capsule fuselage, swept main wings and tailplane. */
    private fun airplanePath(): Path {
        val shape = Path().apply { addRoundRect(-6.3f, -1.05f, 7.3f, 1.05f, 1.05f, 1.05f, Path.Direction.CW) }
        for (side in floatArrayOf(-1f, 1f)) {
            shape.op(polygon(2.2f, .9f * side, -.6f, 6f * side, -2.2f, 6f * side, -1.2f, .9f * side), Path.Op.UNION)
            shape.op(polygon(-3.9f, .9f * side, -5.3f, 3.2f * side, -6.3f, 3.2f * side, -5.6f, .9f * side), Path.Op.UNION)
        }
        return fit(roundCorners(shape, .5f), 12.11f, .475f, -.115f)
    }

    /**
     * A wedge and two bands, each a radially cut sector grown by a corner radius (core ⊕ disc). Every
     * layer has its own origin; values were fitted to the 16 pt ink at 20 px/pt (IoU 0.97, 0.99, 0.99).
     */
    private fun wifiLayers(scale: Float): List<Path> {
        val x = -.097f
        fun grow(core: Path, radius: Float) = fill(core) {
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = 2 * radius
            strokeJoin = Paint.Join.ROUND
        }
        fun oval(y: Float, r: Float) = RectF(x - r, y - r, x + r, y + r)
        /** [halfAngle] is measured from straight up; edges are radial. */
        fun band(y: Float, halfAngle: Float, centre: Float, thickness: Float, corner: Float): Path {
            val outer = centre + thickness / 2 - corner
            val inner = centre - thickness / 2 + corner
            val outerHalf = halfAngle - Math.toDegrees(asin(corner / outer).toDouble()).toFloat()
            val innerHalf = halfAngle - Math.toDegrees(asin(corner / inner).toDouble()).toFloat()
            return grow(Path().apply {
                arcTo(oval(y, outer), -90f - outerHalf, 2 * outerHalf, true)
                arcTo(oval(y, inner), -90f + innerHalf, -2 * innerHalf)
                close()
            }, corner)
        }
        fun wedge(y: Float, halfAngle: Float, radius: Float, corner: Float): Path {
            val arc = radius - corner
            val half = halfAngle - Math.toDegrees(asin(corner / arc).toDouble()).toFloat()
            return grow(Path().apply {
                moveTo(x, y - corner / sin(Math.toRadians(halfAngle.toDouble())).toFloat())
                arcTo(oval(y, arc), -90f - half, 2 * half)
                close()
            }, corner)
        }
        val layers = listOf(
            wedge(6.964f, 50.62f, 4.227f, 1.116f),
            band(6.562f, 48.63f, 7.164f, 2.655f, 1.258f),
            band(6.124f, 48.99f, 11.406f, 2.649f, 1.324f))
        if (scale != 1f) layers.forEach { it.transform(Matrix().apply { setScale(scale, scale) }) }
        return layers
    }
}
