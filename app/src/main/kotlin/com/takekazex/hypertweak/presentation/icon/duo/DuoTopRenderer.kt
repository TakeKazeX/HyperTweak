package com.takekazex.hypertweak.presentation.icon.duo

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.withSave

/** Cache each display's last run and cutout. Animation changes the pose, never the glyph metrics. */
internal class DuoTopRenderer {
    private val digits = DuoGlyphs.Run(DuoGlyphs.HEAVY, 11f)
    private val ink = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var last: Layout? = null
    // Flattened ink of the last glyph run. Panel motion changes the ring size every frame; only the
    // cheap cutout pass reruns then, never the path flattening.
    private var inkValue = -1
    private var inkBolt = false
    private var inkPoints = FloatArray(0)

    data class Layout(val geometry: DuoTopGeometry.Header, val text: String, val sizes: DuoSizes,
                      val value: Int)

    fun measure(percent: Int, number: Boolean, charging: Boolean, sizes: DuoSizes): Layout? {
        val bolt = DuoTopGeometry.showsBolt(percent, number, charging)
        if (!number && !bolt) return null
        val value = if (number) percent.coerceIn(1, 100) else 0
        last?.let { if (it.value == value && it.geometry.bolt == bolt && it.sizes == sizes) return it }
        val text = if (number) value.toString() else ""
        if (number) digits.set(text)
        val width = if (number) digits.bounds.width() else 0f
        if (inkValue != value || inkBolt != bolt) {
            val gap = if (number && bolt) DuoTopGeometry.NUMBER_BOLT_GAP else 0f
            ink.rewind()
            if (number) ink.addPath(digits.ink, if (bolt) -(DuoTopGeometry.BOLT_WIDTH + gap) / 2 else 0f, 0f)
            if (bolt) ink.addPath(DuoGlyphs.bolt, (width + gap) / 2, 0f)
            inkPoints = ink.approximate(.04f)
            inkValue = value
            inkBolt = bolt
        }
        val geometry = DuoTopGeometry.measure(inkPoints, width, if (number) digits.bounds.height() else 0f, bolt, sizes)
        return Layout(geometry, text, sizes, value).also { last = it }
    }

    fun drawBolt(canvas: Canvas, tint: Int, alpha: Int) =
        DuoGlyphs.draw(canvas, paint, DuoGlyphs.bolt, 0f, 0f, 1f, tint, alpha)

    fun draw(canvas: Canvas, layout: Layout, foreground: Int, opacity: Int,
             drawNumber: Boolean = true, drawBolt: Boolean = true) = canvas.withSave {
        val top = layout.geometry
        translate(DuoScene.MID, top.centerY)
        scale(top.scale, top.scale)
        if (top.number && drawNumber) DuoGlyphs.draw(this, paint, digits.ink,
            (top.numberWidth - top.rawWidth) / 2, 0f, 1f, foreground, opacity)
        if (top.bolt && drawBolt) {
            translate((top.rawWidth - DuoTopGeometry.BOLT_WIDTH) / 2, 0f)
            drawBolt(this, foreground, opacity)
        }
    }
}
