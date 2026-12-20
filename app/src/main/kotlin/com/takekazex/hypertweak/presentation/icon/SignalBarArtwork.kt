package com.takekazex.hypertweak.presentation.icon

import com.takekazex.hypertweak.settings.contract.REFERENCE_BAR_GAP
import com.takekazex.hypertweak.settings.contract.SignalArtworkStyle
import java.util.Locale

/**
 * Signal artwork for every [SignalArtworkStyle], generated from per-family bar geometry on a
 * 20-unit-high canvas. Each row holds four bottom-aligned rounded bars, [REFERENCE_BAR_GAP] plus
 * the user's spacing apart. HyperOS and iOS reproduce the measured contours of the artwork they
 * replaced (bar width, corner, tops and bottoms per level); HarmonyOS (Capsule) grows linearly
 * from a dot. iOS keeps its measured shape but is scaled uniformly (bars, corners and margins, not
 * the shared gap) so each layout's ink spans HyperOS's rows top to bottom; otherwise its thicker,
 * taller bars read a size larger than HyperOS and the native Wi-Fi beside them. Every bar of every family has the topology `M CCC H CCC V CCC H CCC V Z`, which
 * `DuoSignalBars` requires to morph Duo's circular dots into bars.
 */
object SignalBarArtwork {
    const val HEIGHT = 20f

    /** One row of four bars: shared [bottom] and the top edge per level 1..4. */
    private class Row(val bottom: Float, val tops: List<Float>) {
        fun scaled(map: (Float) -> Float) = Row(map(bottom), tops.map(map))
    }

    private class Layout(val barWidth: Float, val rows: List<Row>) {
        val inkTop: Float get() = rows.minOf { it.tops.min() }
        val inkBottom: Float get() = rows.maxOf { it.bottom }
    }

    private class Family(
        val left: Float,
        val right: Float,
        /** Corner radius; null means fully rounded ends (half the bar width). */
        val radius: Float?,
        val corner: Corner,
        val single: Layout,
        /** Upper row first. */
        val stacked: Layout,
        /** Scale each layout so its ink spans HyperOS's matching layout vertically. */
        val matchHyperOsHeight: Boolean = false
    )

    /**
     * A corner from the left edge (0, r) to the top edge (r, 0), as cubic control points
     * (c1, c2, end) in units of r, with the sharp corner at the origin, x right and y down.
     */
    private enum class Corner(val cubics: List<FloatArray>) {
        /** A quarter circle as three 30-degree cubics, the segmentation of `DuoSignalBars.circle`. */
        CIRCULAR(circularCorner()),

        /** HyperOS's measured corner: three cubics, tighter than a circle at 45°. */
        HYPEROS(listOf(
            floatArrayOf(0f, .64997f, 0f, .47495f, .06809f, .34125f),
            floatArrayOf(.12803f, .22366f, .22362f, .12804f, .34121f, .06812f),
            floatArrayOf(.47493f, 0f, .64990f, 0f, 1f, 0f)
        ))
    }

    private fun circularCorner(): List<FloatArray> {
        val step = Math.PI / 6.0
        val k = 4.0 / 3.0 * kotlin.math.tan(step / 4.0)
        // Centre (1, 1); from angle pi (the left edge) to 3pi/2 (the top edge), y down.
        return (0 until 3).map { segment ->
            val a = Math.PI + segment * step
            val b = a + step
            doubleArrayOf(
                1 + cos(a) - k * sin(a), 1 + sin(a) + k * cos(a),
                1 + cos(b) + k * sin(b), 1 + sin(b) - k * cos(b),
                1 + cos(b), 1 + sin(b)
            ).map { it.toFloat() }.toFloatArray()
        }
    }

    private fun cos(value: Double) = kotlin.math.cos(value)
    private fun sin(value: Double) = kotlin.math.sin(value)

    private fun linear(bottom: Float, width: Float, tallest: Float) =
        Row(bottom, (1..4).map { level -> bottom - (width + (tallest - width) * (level - 1) / 3f) })

    private fun flat(bottom: Float, top: Float) = Row(bottom, List(4) { top })

    private val HYPEROS = Family(
        left = 2.16016f,
        // Keeps the canvas 20 units wide at the reference gap, as the measured artwork.
        right = HEIGHT - 2.16016f - 4 * 2.48f - 3 * REFERENCE_BAR_GAP,
        radius = 1.05447f,
        corner = Corner.HYPEROS,
        single = Layout(2.48f, listOf(Row(16.0266f, listOf(12.0305f, 9.76379f, 6.66663f, 3.97327f)))),
        stacked = Layout(2.48f, listOf(
            Row(11.9695f, listOf(9.27002f, 7.8147f, 5.76013f, 3.97327f)),
            flat(16.0267f, 13.3219f)
        ))
    )

    // Fit the combined status bar's 10.33 pt ink into the shared signal viewport.
    fun duoSingle(): SignalArtwork {
        val scale = (HYPEROS.single.inkBottom - HYPEROS.single.inkTop) / 10.33f
        val bottom = HYPEROS.single.inkBottom
        val row = Row(bottom, List(4) { bottom - (6f + it * 4.33f / 3f) * scale })
        val duo = Family(HYPEROS.left, HYPEROS.left, null, Corner.CIRCULAR,
            Layout(2.67f * scale, listOf(row)), HYPEROS.stacked)
        return artwork(duo, false, 1.67f * scale - REFERENCE_BAR_GAP)
    }

    private val IOS = Family(
        left = 2.333f,
        right = 2.335f,
        radius = null,
        corner = Corner.CIRCULAR,
        single = Layout(3.29f, listOf(Row(16.165f, listOf(11.4149f, 9.19495f, 6.625f, 3.83496f)))),
        stacked = Layout(3.29f, listOf(
            Row(11.34f, listOf(7.39343f, 6.40344f, 4.72668f, 3.05005f)),
            flat(16.6958f, 13.0768f)
        )),
        matchHyperOsHeight = true
    )

    private val CAPSULE = Family(
        left = 2.3f,
        right = 2.3f,
        radius = null,
        corner = Corner.CIRCULAR,
        single = Layout(3f, listOf(linear(16.2f, 3f, 12.4f))),
        stacked = Layout(2.2f, listOf(linear(9.2f, 2.2f, 6f), linear(16.8f, 2.2f, 6f)))
    )

    private fun family(style: SignalArtworkStyle) = when (style) {
        SignalArtworkStyle.HYPEROS3 -> HYPEROS
        SignalArtworkStyle.IOS27 -> IOS
        SignalArtworkStyle.CAPSULE -> CAPSULE
    }

    /** [extraGap] widens every gap between bars, in canvas units; non-finite counts as 0. */
    fun single(style: SignalArtworkStyle, extraGap: Float = 0f): SignalArtwork =
        artwork(family(style), stacked = false, extraGap)

    fun stacked(style: SignalArtworkStyle, extraGap: Float = 0f): SignalArtwork =
        artwork(family(style), stacked = true, extraGap)

    /** [family] at the requested layout, scaled when it matches HyperOS's height. */
    private class Sized(val left: Float, val right: Float, val radius: Float?, val layout: Layout)

    private fun sized(family: Family, stacked: Boolean): Sized {
        val layout = if (stacked) family.stacked else family.single
        if (!family.matchHyperOsHeight) return Sized(family.left, family.right, family.radius, layout)
        val reference = if (stacked) HYPEROS.stacked else HYPEROS.single
        val scale = (reference.inkBottom - reference.inkTop) / (layout.inkBottom - layout.inkTop)
        val y = { value: Float -> reference.inkTop + (value - layout.inkTop) * scale }
        return Sized(family.left * scale, family.right * scale, family.radius?.times(scale),
            Layout(layout.barWidth * scale, layout.rows.map { it.scaled(y) }))
    }

    private fun artwork(family: Family, stacked: Boolean, extraGap: Float): SignalArtwork {
        val sized = sized(family, stacked)
        val layout = sized.layout
        val gap = (REFERENCE_BAR_GAP + extraGap.takeIf(Float::isFinite).orZero()).coerceAtLeast(0f)
        // Rounded to the path-data precision, so the canvas matches the coordinates exactly.
        val width = format(sized.left + 4 * layout.barWidth + 3 * gap + sized.right).toFloat()
        val rows = layout.rows.map { row ->
            (1..4).map { level ->
                val x = sized.left + (level - 1) * (layout.barWidth + gap)
                bar(x, row.tops[level - 1], layout.barWidth, row.bottom, sized.radius, family.corner)
            }
        }
        val bounds = layout.rows.map { row ->
            SignalArtwork.RowBounds(sized.left, row.tops.min(), width - sized.right, row.bottom)
        }
        return SignalArtwork(width, HEIGHT, rows, bounds)
    }

    /** One bar's closed contour as path data, clockwise from the top-left corner. */
    private fun bar(x: Float, top: Float, width: Float, bottom: Float, radius: Float?,
                    corner: Corner): String {
        val height = bottom - top
        val r = minOf(radius ?: (width / 2), width / 2, height / 2)
        val right = x + width
        // Maps a corner-template point (a, b) to each corner, clockwise from the top-left.
        val corners: List<(Float, Float) -> Pair<Float, Float>> = listOf(
            { a, b -> x + a to top + b },
            { a, b -> right - b to top + a },
            { a, b -> right - a to bottom - b },
            { a, b -> x + b to bottom - a }
        )
        val d = StringBuilder("M${p(x, top + r)}")
        corners.forEachIndexed { index, map ->
            for (c in corner.cubics) {
                val (x1, y1) = map(c[0] * r, c[1] * r)
                val (x2, y2) = map(c[2] * r, c[3] * r)
                val (x3, y3) = map(c[4] * r, c[5] * r)
                d.append("C${p(x1, y1, x2, y2, x3, y3)}")
            }
            when (index) {
                0 -> d.append("H${format(right - r)}")
                1 -> d.append("V${format(bottom - r)}")
                2 -> d.append("H${format(x + r)}")
                3 -> d.append("V${format(top + r)}Z")
            }
        }
        return d.toString()
    }

    private fun Float?.orZero() = this ?: 0f

    private fun p(vararg v: Float) = v.joinToString(" ") { format(it) }

    private fun format(value: Float): String =
        String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.').let { if (it == "-0") "0" else it }
}
