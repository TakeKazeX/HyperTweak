package com.takekazex.hypertweak.hook.rules.systemui.icon

import com.takekazex.hypertweak.settings.contract.SignalWeight

import com.takekazex.hypertweak.settings.contract.SignalArtworkStyle
import com.takekazex.hypertweak.settings.contract.StackedSpacing
import com.takekazex.hypertweak.settings.contract.REFERENCE_BAR_GAP
import com.takekazex.hypertweak.presentation.icon.SignalArtwork
import com.takekazex.hypertweak.presentation.icon.SignalBarArtwork

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

/** Independent bounds from the generated contours, including cubic derivative extrema. */
class SignalArtworkGeometryTest {
    private data class Bounds(val left: Double, val top: Double, val right: Double, val bottom: Double)
    private val tokens = Regex("[A-Za-z]|[-+]?(?:[0-9]*[.][0-9]+|[0-9]+)(?:[eE][-+]?[0-9]+)?")

    private fun extrema(v: List<Double>): List<Double> {
        val a = -v[0] + 3*v[1] - 3*v[2] + v[3]
        val b = 2*(v[0] - 2*v[1] + v[2])
        val c = v[1] - v[0]
        val ts = mutableListOf(0.0, 1.0)
        if (abs(a) < 1e-12) {
            if (abs(b) > 1e-12) ts += -c/b
        } else if (b*b - 4*a*c >= 0) {
            val d = sqrt(b*b - 4*a*c)
            ts += (-b-d)/(2*a); ts += (-b+d)/(2*a)
        }
        return ts.filter { it in 0.0..1.0 }.map { t ->
            val u = 1-t
            u*u*u*v[0] + 3*u*u*t*v[1] + 3*u*t*t*v[2] + t*t*t*v[3]
        }
    }

    private fun bounds(path: String): Bounds {
        val t = tokens.findAll(path).map { it.value }.toList()
        var i = 0; var x = 0.0; var y = 0.0; var sx = 0.0; var sy = 0.0
        val xs = mutableListOf<Double>(); val ys = mutableListOf<Double>()
        fun n() = t[i++].toDouble()
        while (i < t.size) {
            when (val command = t[i++]) {
                "M" -> { x=n(); y=n(); sx=x; sy=y; xs+=x; ys+=y }
                "H" -> { x=n(); xs+=x; ys+=y }
                "V" -> { y=n(); xs+=x; ys+=y }
                "Z" -> { x=sx; y=sy; xs+=x; ys+=y }
                "C" -> {
                    val x1=n(); val y1=n(); val x2=n(); val y2=n(); val nx=n(); val ny=n()
                    xs+=extrema(listOf(x,x1,x2,nx)); ys+=extrema(listOf(y,y1,y2,ny)); x=nx; y=ny
                }
                else -> error("Unreviewed path command: $command")
            }
        }
        return Bounds(xs.min(),ys.min(),xs.max(),ys.max())
    }

    /** Each bar's path data by its artwork id: `signal_{level}`, or `signal_{row}_{level}` with row 1 upper. */
    private fun ids(artwork: SignalArtwork): Map<String, String> = buildMap {
        artwork.rows.forEachIndexed { row, bars ->
            bars.forEachIndexed { index, d ->
                put(if (artwork.rows.size > 1) "signal_${row + 1}_${index + 1}" else "signal_${index + 1}", d)
            }
        }
    }

    @Test fun realArtworkRemainsInsideCanvasAndEachHandoffCropAtEveryWeight() {
        val artwork = SignalArtworkStyle.entries.flatMap { style ->
            // Every spacing the settings accept keeps the same guarantees; 1 dp = 1 unit of the
            // 20-unit canvas on the common 20 dp status-bar icon.
            listOf(StackedSpacing.BAR_GAP_RANGE_DP.start, StackedSpacing.DEFAULT_BAR_GAP_DP,
                StackedSpacing.BAR_GAP_RANGE_DP.endInclusive).map { dp ->
                Triple(style, "${style.name} spacing $dp dp", SignalBarArtwork.stacked(style, dp))
            }
        }
        for ((style, family, source) in artwork) {
            val width = source.width.toDouble()
            val height = source.height.toDouble()
            assertEquals(20.0, height, 0.0)
            val split = style.stackedSplitFraction * height
            val paths = ids(source)
            assertEquals(8, paths.size)
            for (weight in listOf(0f, .5f, 1f)) {
                val stroke = SignalWeight.strokeWidth(weight).toDouble()
                assertEquals(weight * .9, stroke, .00001)
                val half = stroke / 2
                val rows = mutableMapOf<Int, MutableList<Bounds>>()
                for ((id, d) in paths) {
                    val b = bounds(d)
                    val row = id.split("_")[1].toInt()
                    assertTrue(b.left-half > 0 && b.right+half < width)
                    assertTrue(b.top-half > 0 && b.bottom+half < height)
                    // Production now renders at 1.2x inside a CENTER-aligned native slot.
                    // Even the maximum weight must leave both vertical edges unclipped.
                    assertTrue((b.top - half - height / 2) * 1.2 + height / 2 > 0)
                    assertTrue((b.bottom + half - height / 2) * 1.2 + height / 2 < height)
                    if (row == 1) assertTrue("$family top row crosses crop", b.bottom+half < split)
                    else assertTrue("$family bottom row crosses crop", b.top-half > split)
                    rows.getOrPut(row) { mutableListOf() } += b
                }
                assertEquals(setOf(1,2), rows.keys)
                // Every family defaults to HyperOS's gap between bars.
                if (family.endsWith("spacing 0.0 dp")) rows.values.forEach { row ->
                    val sorted = row.sortedBy { it.left }
                    for (i in 0 until 3) assertEquals("$family bar gap", REFERENCE_BAR_GAP.toDouble(),
                        sorted[i + 1].left - sorted[i].right, .02)
                }
                assertTrue(rows.getValue(2).minOf { it.top } - rows.getValue(1).maxOf { it.bottom } - stroke > .45)
            }
        }
        for (bad in listOf(-1f, Float.NaN, Float.POSITIVE_INFINITY)) assertEquals(0f, SignalWeight.strokeWidth(bad))
    }

    /** Bounds of each `<path id d>` in a measured golden SVG. */
    private fun barBounds(source: String): Map<String, Bounds> {
        val paths = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(source.byteInputStream())
            .getElementsByTagName("path")
        return (0 until paths.length).associate { i ->
            val attrs = paths.item(i).attributes
            attrs.getNamedItem("id").nodeValue to bounds(attrs.getNamedItem("d").nodeValue)
        }
    }

    private fun barBounds(artwork: SignalArtwork): Map<String, Bounds> = ids(artwork).mapValues { bounds(it.value) }

    /**
     * The generated HyperOS and iOS bars match the measured artwork they replaced (kept as test
     * resources): same width, top and bottom per bar, and the same left edges once the iOS gap
     * (2.06) is brought to the reference gap. iOS is additionally scaled uniformly so its ink
     * spans HyperOS's: the golden is mapped by that one factor, anchored at HyperOS's ink top.
     */
    @Test fun generatedHyperOsAndIosMatchTheReplacedArtwork() {
        for ((style, name, measuredGap) in listOf(
            Triple(SignalArtworkStyle.HYPEROS3, "HyperOS3", REFERENCE_BAR_GAP.toDouble()),
            Triple(SignalArtworkStyle.IOS27, "iOS27", 2.06)
        )) for (stacked in listOf(false, true)) {
            val golden = barBounds(File("src/test/resources/signal-golden/Signal-$name-${if (stacked) "Stacked" else "Single"}.svg").readText())
            val generated = barBounds(if (stacked) SignalBarArtwork.stacked(style) else SignalBarArtwork.single(style))
            val hyperOs = barBounds(File("src/test/resources/signal-golden/Signal-HyperOS3-${if (stacked) "Stacked" else "Single"}.svg").readText()).values
            val inkTop = golden.values.minOf { it.top }
            val scale = (hyperOs.maxOf { it.bottom } - hyperOs.minOf { it.top }) / (golden.values.maxOf { it.bottom } - inkTop)
            val top = hyperOs.minOf { it.top }
            assertEquals("$name stacked=$stacked ids", golden.keys, generated.keys)
            for ((id, old) in golden) {
                val new = generated.getValue(id)
                val level = id.last().digitToInt()
                val label = "$name stacked=$stacked $id"
                assertEquals("$label top", top + (old.top - inkTop) * scale, new.top, .012)
                assertEquals("$label bottom", top + (old.bottom - inkTop) * scale, new.bottom, .012)
                assertEquals("$label width", (old.right - old.left) * scale, new.right - new.left, .012)
                assertEquals("$label left", old.left * scale + (level - 1) * (REFERENCE_BAR_GAP - measuredGap * scale), new.left, .012)
            }
        }
    }

    /** Duo morphs its circular dots into the bars of every family through this exact topology. */
    @Test fun everyFamilyKeepsDuoTopology() {
        for (style in SignalArtworkStyle.entries) for (source in listOf(SignalBarArtwork.single(style), SignalBarArtwork.stacked(style))) {
            val d = source.rows.flatten()
            assertTrue(d.size == 4 || d.size == 8)
            for (path in d) assertEquals("$style", "MCCCHCCCVCCCHCCCVZ", path.filter { it.isLetter() })
        }
    }
}
