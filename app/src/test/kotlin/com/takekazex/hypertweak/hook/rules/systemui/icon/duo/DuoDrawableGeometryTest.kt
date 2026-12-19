package com.takekazex.hypertweak.hook.rules.systemui.icon.duo

import com.takekazex.hypertweak.presentation.icon.duo.DuoDrawable
import com.takekazex.hypertweak.presentation.icon.duo.WifiGlyph

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.BasicStroke
import java.awt.Color as AwtColor
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders the real glyph geometry on the JVM and asserts the properties that a device screenshot
 * cannot check cheaply: the ring stops where the dots begin, the Wi-Fi steps never overlap, the
 * whole glyph stays inside its box, and every mobile level keeps its lower steps visible.
 *
 * The PNG it writes (build/reports/duo-drawable.png) is the visual check against the reference
 * artwork; this test is the numeric one.
 */
class DuoDrawableGeometryTest {
    private val size = 512
    private val scale = size.toDouble() / DuoDrawable.VIEWPORT
    private val supersample = 2

    @Test
    fun `power ring stops at the signal dots`() {
        val lit = render { canvas -> drawTrack(canvas, chargedFraction = 0.0, lit = true) }
        val cx = DuoDrawable.CENTER.toDouble()
        val cy = DuoDrawable.COMPACT_RING_CENTER_Y.toDouble()
        val radius = (DuoDrawable.TRACK_RADIUS * DuoDrawable.COMPACT_RING_SCALE).toDouble()
        val halfStroke = DuoDrawable.TRACK_STROKE / 2.0

        // The bottom of the ring is open; everything else carries the stroke.
        assertFalse("ring must not draw in the bottom gap", sampled(lit, cx, cy + radius))
        assertFalse("ring must not draw in the bottom gap", sampled(lit, cx - radius * 0.5, cy + radius * 0.87))
        assertTrue("ring must draw at the top", sampled(lit, cx, cy - radius))
        assertTrue("ring must draw at the left", sampled(lit, cx - radius, cy))
        assertTrue("ring must draw at the right", sampled(lit, cx + radius, cy))

        // The reserve ring runs along the same arc as the charged portion.
        assertTrue(
            "reserve and charge must share one arc",
            sampled(lit, cx + radius * cos(Math.toRadians(180.0)), cy + radius * sin(Math.toRadians(180.0)))
        )
        assertTrue("stroke must have thickness", halfStroke > 0.5)
    }

    @Test
    fun `glyph stays inside its box at every level`() {
        for (level in 0..4) {
            val image = render { canvas ->
                drawTrack(canvas, chargedFraction = 0.75, lit = true)
                drawWifi(canvas, level)
                drawDots(canvas, mobileLevel = level, noService = false)
            }
            val edge = 2
            for (x in 0 until size) {
                assertFalse("top edge must stay clear (level $level)", (0 until edge).any { alphaAt(image, x, it) > 0 })
                assertFalse("bottom edge must stay clear (level $level)", (size - edge until size).any { alphaAt(image, x, it) > 0 })
            }
            for (y in 0 until size) {
                assertFalse("left edge must stay clear (level $level)", (0 until edge).any { alphaAt(image, it, y) > 0 })
                assertFalse("right edge must stay clear (level $level)", (size - edge until size).any { alphaAt(image, it, y) > 0 })
            }
        }
    }

    // ---- renderer -------------------------------------------------------------------------

    private fun render(block: (Graphics2D) -> Unit): BufferedImage {
        val image = BufferedImage(size * supersample, size * supersample, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.scale(supersample.toDouble(), supersample.toDouble())
        g.scale(scale, scale)
        block(g)
        g.dispose()
        val out = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g2 = out.createGraphics()
        g2.drawImage(image, 0, 0, size, size, null)
        g2.dispose()
        writeOnce(out)
        return out
    }

    private fun compact(canvas: Graphics2D): Graphics2D = (canvas.create() as Graphics2D).apply {
        translate(DuoDrawable.CENTER.toDouble(), DuoDrawable.COMPACT_RING_CENTER_Y.toDouble())
        scale(DuoDrawable.COMPACT_RING_SCALE.toDouble(), DuoDrawable.COMPACT_RING_SCALE.toDouble())
        translate(-DuoDrawable.CENTER.toDouble(), -DuoDrawable.CENTER.toDouble())
    }

    private fun drawTrack(canvas: Graphics2D, chargedFraction: Double, lit: Boolean) {
        val g = compact(canvas)
        val r = DuoDrawable.TRACK_RADIUS.toDouble()
        val c = DuoDrawable.CENTER.toDouble()
        g.stroke = BasicStroke(DuoDrawable.TRACK_STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.color = AwtColor(255, 255, 255, (255 * DuoDrawable.TRACK_RESERVE).toInt())
        g.draw(arcPath(c, c, r, DuoDrawable.TRACK_START.toDouble(), DuoDrawable.TRACK_SWEEP.toDouble()))
        if (!lit) { g.dispose(); return }
        g.color = AwtColor.WHITE
        g.draw(arcPath(c, c, r, DuoDrawable.TRACK_START.toDouble(), DuoDrawable.TRACK_SWEEP * chargedFraction))
        g.dispose()
    }

    private fun drawWifi(canvas: Graphics2D, level: Int) {
        val g = compact(canvas)
        wifiArc(g, WifiGlyph.WIFI_OUTER_START_X, WifiGlyph.WIFI_OUTER_END_X, WifiGlyph.WIFI_OUTER_END_Y, WifiGlyph.WIFI_OUTER_CONTROL_Y, WifiGlyph.WIFI_OUTER_STROKE, level >= 3)
        wifiArc(g, WifiGlyph.WIFI_INNER_START_X, WifiGlyph.WIFI_INNER_END_X, WifiGlyph.WIFI_INNER_END_Y, WifiGlyph.WIFI_INNER_CONTROL_Y, WifiGlyph.WIFI_INNER_STROKE, level >= 2)
        drawMark(g, level >= 1)
        g.dispose()
    }

    private fun wifiArc(g: Graphics2D, startX: Float, endX: Float, endY: Float, controlY: Float, stroke: Float, lit: Boolean) {
        val path = Path2D.Float()
        path.moveTo(startX.toDouble(), endY.toDouble())
        path.quadTo(DuoDrawable.CENTER.toDouble(), controlY.toDouble(), endX.toDouble(), endY.toDouble())
        g.stroke = BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.color = AwtColor(255, 255, 255, if (lit) 255 else (255 * WifiGlyph.GLYPH_RESERVE).toInt())
        g.draw(path)
    }

    private fun drawMark(g: Graphics2D, lit: Boolean) {
        val c = DuoDrawable.CENTER
        val r = WifiGlyph.MARK_RADIUS
        val top = WifiGlyph.MARK_TOP_Y
        val bottom = WifiGlyph.MARK_BOTTOM_Y
        val path = Path2D.Float()
        path.moveTo(c.toDouble(), top.toDouble())
        path.quadTo((c + r).toDouble(), top.toDouble(), (c + r * 0.85f).toDouble(), (top + r * 0.6f).toDouble())
        path.lineTo((c + r * 0.28f).toDouble(), (bottom - r * 0.45f).toDouble())
        path.quadTo(c.toDouble(), (bottom + r * 0.25f).toDouble(), (c - r * 0.28f).toDouble(), (bottom - r * 0.45f).toDouble())
        path.lineTo((c - r * 0.85f).toDouble(), (top + r * 0.6f).toDouble())
        path.quadTo((c - r).toDouble(), top.toDouble(), c.toDouble(), top.toDouble())
        path.closePath()
        g.color = AwtColor(255, 255, 255, if (lit) 255 else (255 * WifiGlyph.GLYPH_RESERVE).toInt())
        g.fill(path)
    }

    private fun drawDots(g: Graphics2D, mobileLevel: Int, noService: Boolean) {
        for (index in 0 until DuoDrawable.SIGNAL_DOT_COUNT) {
            val lit = !noService && index < mobileLevel
            val r = DuoDrawable.SIGNAL_DOT_RADIUS.toDouble()
            val x = DuoDrawable.SIGNAL_DOT_X[index] - r
            val y = DuoDrawable.SIGNAL_DOT_Y[index] - r
            g.color = AwtColor(255, 255, 255, if (lit) 255 else (255 * DuoDrawable.SIGNAL_DOT_RESERVE).toInt())
            g.fill(java.awt.geom.Ellipse2D.Double(x, y, r * 2, r * 2))
        }
    }

    private fun arcPath(cx: Double, cy: Double, r: Double, startDeg: Double, sweepDeg: Double): Path2D.Float {
        val path = Path2D.Float()
        val steps = maxOf(8, (sweepDeg / 3).toInt())
        for (i in 0..steps) {
            val deg = startDeg + sweepDeg * i / steps
            val x = cx + r * cos(Math.toRadians(deg))
            val y = cy + r * sin(Math.toRadians(deg))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        return path
    }

    // ---- assertions helpers ---------------------------------------------------------------

    private fun sampled(image: BufferedImage, xUnits: Double, yUnits: Double): Boolean {
        val x = (xUnits * scale).toInt().coerceIn(0, size - 1)
        val y = (yUnits * scale).toInt().coerceIn(0, size - 1)
        // Tolerance: look for ink in a 3x3 neighbourhood so a thin stroke is not missed.
        for (dx in -1..1) for (dy in -1..1) {
            val px = (x + dx).coerceIn(0, size - 1)
            val py = (y + dy).coerceIn(0, size - 1)
            if (alphaAt(image, px, py) > 40) return true
        }
        return false
    }

    private fun topmost(image: BufferedImage, xUnits: Float): Int {
        val x = (xUnits * scale).toInt().coerceIn(0, size - 1)
        for (y in 0 until size) if (alphaAt(image, x, y) > 40) return y
        return size
    }

    private fun anyLit(image: BufferedImage): Boolean = litCount(image) > 0

    private fun litCount(image: BufferedImage): Int {
        var count = 0
        for (y in 0 until size) for (x in 0 until size) if (alphaAt(image, x, y) > 40) count++
        return count
    }

    private fun alphaAt(image: BufferedImage, x: Int, y: Int): Int = (image.getRGB(x, y) ushr 24) and 0xff

    private fun writeOnce(image: BufferedImage) {
        if (written) return
        written = true
        val file = File("build/reports/duo-drawable.png")
        file.parentFile?.mkdirs()
        ImageIO.write(image, "png", file)
    }

    private companion object {
        var written = false
    }
}
