package com.takekazex.hypertweak.hook.rules.systemui.icon

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.ViewGroup
import android.widget.ImageView
import com.takekazex.hypertweak.util.logging.DebugLog
import kotlin.math.ceil

/**
 * Keeps a stacked per-row type label that has no carrier destination at its home position and
 * blurs/fades it with the drag, instead of letting it vanish when the control-center copies are
 * masked. It replays the bound source icon clipped to the label, so tint and resources stay the
 * host's; progress drives it both ways, so pushing the panel back brings the label back.
 */
internal class LabelFadeLayer {
    private companion object {
        /** The label is gone by this share of the drag. */
        const val FADE_END = .55f
        /** Blur radius at [FADE_END], in label heights. */
        const val MAX_BLUR = .45f
    }

    private var host: ViewGroup? = null
    private var source: ImageView? = null
    private val labelBox = RectF()
    private val local = RectF()
    private val matrix = Matrix()
    private val inverse = Matrix()
    private var fraction = 0f
    private val node = RenderNode("HyperTweakLabelFade")
    private var failed = false

    private val layer = object : Drawable() {
        override fun draw(canvas: Canvas) {
            val glyph = source ?: return
            if (failed || labelBox.isEmpty || fraction >= 1f || !glyph.isAttachedToWindow) return
            try {
                val alpha = 1f - fraction
                if (canvas.isHardwareAccelerated) {
                    val pad = ceil(labelBox.height() * MAX_BLUR * 2f).toInt()
                    val width = ceil(labelBox.width()).toInt() + 2 * pad
                    val height = ceil(labelBox.height()).toInt() + 2 * pad
                    node.setPosition(0, 0, width, height)
                    val recording = node.beginRecording(width, height)
                    try {
                        recording.translate(pad - labelBox.left, pad - labelBox.top)
                        drawLabel(recording, glyph)
                    } finally { node.endRecording() }
                    val radius = labelBox.height() * MAX_BLUR * fraction
                    node.setRenderEffect(if (radius > .5f)
                        RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL) else null)
                    node.alpha = alpha
                    val save = canvas.save()
                    try {
                        canvas.translate(labelBox.left - pad, labelBox.top - pad)
                        canvas.drawRenderNode(node)
                    } finally { canvas.restoreToCount(save) }
                } else {
                    val save = canvas.saveLayerAlpha(labelBox, (alpha * 255).toInt())
                    try { drawLabel(canvas, glyph) } finally { canvas.restoreToCount(save) }
                }
            } catch (error: Throwable) {
                failed = true
                DebugLog.w("IconPanel", "stacked label fade failed", error)
            }
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** The source icon in root coordinates, clipped to the label box. */
    private fun drawLabel(canvas: Canvas, glyph: ImageView) {
        val save = canvas.save()
        try {
            canvas.clipRect(labelBox)
            canvas.concat(matrix)
            PanelSourceGlyph.draw(canvas, glyph, glyph.width.toFloat(), glyph.height.toFloat(), 255)
        } finally { canvas.restoreToCount(save) }
    }

    /**
     * [label] is the label box as fractions of [glyph]'s drawable; [progress] is the drag (0 home,
     * 1 open). Returns false when the source cannot be drawn.
     */
    fun update(root: ViewGroup, glyph: ImageView, label: RectF, progress: Float): Boolean {
        val drawable = glyph.drawable
        if (!root.isAttachedToWindow || !glyph.isAttachedToWindow || drawable == null ||
            glyph.width <= 0 || glyph.height <= 0 || !progress.isFinite()) { clear(); return false }
        if (host !== root) { clear(); host = root; root.overlay.add(layer) }
        source = glyph
        local.set(drawable.bounds)
        glyph.imageMatrix.mapRect(local)
        local.offset(glyph.paddingLeft.toFloat(), glyph.paddingTop.toFloat())
        local.set(local.left + local.width() * label.left, local.top + local.height() * label.top,
            local.left + local.width() * label.right, local.top + local.height() * label.bottom)
        // glyph-local -> root-local, applied to the replayed glyph and its label box alike.
        matrix.reset(); glyph.transformMatrixToGlobal(matrix)
        inverse.reset(); root.transformMatrixToGlobal(inverse)
        if (!inverse.invert(inverse)) { clear(); return false }
        matrix.postConcat(inverse)
        labelBox.set(local); matrix.mapRect(labelBox)
        fraction = (progress / FADE_END).coerceIn(0f, 1f)
        layer.setBounds(0, 0, root.width, root.height)
        layer.invalidateSelf()
        return true
    }

    fun clear() {
        host?.overlay?.remove(layer)
        host = null; source = null; labelBox.setEmpty(); failed = false
        node.discardDisplayList()
    }
}
