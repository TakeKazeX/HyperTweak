package com.takekazex.hypertweak.presentation.icon

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.util.Xml
import androidx.core.graphics.PathParser
import com.takekazex.hypertweak.settings.contract.MobileTypeLabelStyle
import com.takekazex.hypertweak.settings.contract.MobileTypeTypography
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import kotlin.math.ceil
import kotlin.math.max

/**
 * Per-row network type labels drawn beside the stacked bars, each SIM's label at its own row.
 *
 * Visibility is the host's: labels appear only while the host shows the active data SIM's
 * standalone type label, so the keep-on-Wi-Fi and hide-when-disconnected gates still apply.
 * Each row then shows its own SIM's host label (`getShowName`), never one invented from radio
 * strength.
 */
internal object StackedTypeLabels {
    private const val MAX_LABEL_LENGTH = 8
    /** Picture units per artwork height; text replays as vector commands at any bitmap size. */
    private const val PICTURE_HEIGHT = 100f
    /** Anti-aliasing margin around a label's ink box, in picture units. */
    private const val INK_PAD = 1.5f
    private val stackedBar = Regex("signal_([12])_[1-4]")
    private val singleBar = Regex("signal_[1-4]")

    /**
     * The composed artwork; the bars-only picture fills [barsStart]..[barsEnd] (fractions of the
     * width), so the panel handover can morph the bars alone. [labelBounds] are each label's ink box
     * as fractions of [picture]'s width and height. Boxes of different rows never overlap, so a crop
     * of the tinted holder to one box shows that row's label alone.
     */
    class Labeled(val picture: Picture, val barsStart: Float, val barsEnd: Float, val labelBounds: List<RectF?>)

    data class Style(
        val hideType: Boolean,
        val customText: String?,
        val small5Ga: Boolean
    )

    fun labels(state: MobileSignalState, subIds: List<Int>, style: Style): List<String?> {
        val data = state.subscriptions[state.activeDataSubId]
        val shown = !style.hideType && !state.airplaneMode &&
            data?.typeSingleVisible == true && data.originalDetailVisible
        return subIds.map { subId ->
            val sub = state.subscriptions[subId]
            if (!shown || sub == null || sub.kind != MobileSignalKind.CELLULAR || sub.inService == false) {
                null
            } else {
                (style.customText ?: sub.networkType)?.trim()?.takeIf {
                    it.isNotEmpty() && it.length <= MAX_LABEL_LENGTH && it.none(Char::isISOControl)
                }
            }
        }
    }

    /** The union of each row's bar contours, in viewBox units. */
    fun rowBarBounds(document: IconSvgRenderer.Document, rows: Int): List<RectF> {
        val xml = Xml.newPullParser().apply { setInput(StringReader(document.source)) }
        val bounds = List(rows) { RectF() }
        val found = BooleanArray(rows)
        var event = xml.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && xml.name == "path") {
                val id = xml.getAttributeValue(null, "id").orEmpty()
                val row = if (rows > 1) stackedBar.matchEntire(id)?.groupValues?.get(1)?.toInt()?.minus(1)
                else 0.takeIf { singleBar.matches(id) }
                if (row != null && row in 0 until rows) {
                    val path = PathParser.createPathFromPathData(requireNotNull(xml.getAttributeValue(null, "d")))
                    val part = RectF().also { path.computeBounds(it, true) }
                    if (found[row]) bounds[row].union(part) else bounds[row].set(part)
                    found[row] = true
                }
            }
            event = xml.next()
        }
        require(found.all { it }) { "every row needs bar contours" }
        return bounds
    }

    /**
     * The bars [picture] (recorded at [PICTURE_HEIGHT] for the full viewBox) prefixed by a label
     * column. Labels sit on each row's bar baseline with cap height equal to the tallest bar.
     * Returns null when no row has a label, so the caller keeps the bars-only artwork.
     */
    fun picture(
        document: IconSvgRenderer.Document,
        bars: Picture,
        labels: List<String?>,
        typeface: Typeface?,
        fontVariationSettings: String?,
        typography: MobileTypeTypography,
        small5Ga: Boolean,
        rtl: Boolean,
        /** Label to first bar, as a fraction of the artwork height. */
        gapFraction: Float
    ): Labeled? {
        if (labels.all { it == null }) return null
        val box = document.metadata.viewBox
        val unit = PICTURE_HEIGHT / box.height()
        val rows = rowBarBounds(document, labels.size).map {
            RectF((it.left - box.left) * unit, (it.top - box.top) * unit,
                (it.right - box.left) * unit, (it.bottom - box.top) * unit)
        }
        val paints = rows.map { row ->
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                this.typeface = typeface ?: Typeface.create("sans-serif", Typeface.BOLD)
                if (fontVariationSettings != null) this.fontVariationSettings = fontVariationSettings
                textSize = PICTURE_HEIGHT
                val cap = Rect().also { getTextBounds("H", 0, 1, it) }.height().coerceAtLeast(1)
                textSize = PICTURE_HEIGHT * row.height() / cap
                typography.applyTo(this)
            }
        }
        val parts = labels.map { label ->
            label?.let { if (small5Ga) MobileTypeLabelStyle.small5GaParts(it) else null }
                ?.let { it.baseText to it.suffixText } ?: (label to null)
        }
        val widths = parts.mapIndexed { index, (base, suffix) ->
            val paint = paints[index]
            val suffixPaint = TextPaint(paint).apply { textSize *= MobileTypeLabelStyle.SMALL_5GA_SUFFIX_SCALE }
            (base?.let(paint::measureText) ?: 0f) + (suffix?.let(suffixPaint::measureText) ?: 0f)
        }
        val column = widths.max()
        val barsWidth = box.width() * unit
        val gap = gapFraction.takeIf(Float::isFinite)?.coerceIn(0f, 1f)?.times(PICTURE_HEIGHT) ?: 0f
        // The column takes the start side; the bars keep their outer margin on the end side.
        val barsStart = rows.minOf { it.left }
        val barsEnd = rows.maxOf { it.right }
        val width = ceil(if (rtl) barsEnd + gap + column else column + gap + barsWidth - barsStart)
            .toInt().coerceAtLeast(1)
        val barsLeft = if (rtl) 0f else column + gap - barsStart
        fun drawLabel(canvas: Canvas, index: Int) {
            val (base, suffix) = parts[index]
            if (base == null) return
            val paint = paints[index]
            val suffixPaint = TextPaint(paint).apply { textSize *= MobileTypeLabelStyle.SMALL_5GA_SUFFIX_SCALE }
            // Each label hugs the bars, like the host's label beside its signal.
            val x = if (rtl) barsEnd + gap else column - widths[index]
            val baseline = rows[index].bottom
            canvas.drawText(base, x, baseline, paint)
            if (suffix != null) canvas.drawText(suffix, x + paint.measureText(base), baseline, suffixPaint)
        }
        val composed = Picture().apply {
            val canvas = beginRecording(width, PICTURE_HEIGHT.toInt())
            try {
                drawBars(canvas, bars, barsLeft, barsWidth)
                parts.indices.forEach { drawLabel(canvas, it) }
            } finally {
                endRecording()
            }
        }
        // Each row owns the band up to the midpoint of the gap to its neighbour; the font's line box
        // (ascent/descent) would reach into the other row's glyphs.
        val bands = rows.indices.map { index ->
            val top = if (index == 0) 0f else (rows[index - 1].bottom + rows[index].top) / 2f
            val bottom = if (index == rows.lastIndex) PICTURE_HEIGHT else (rows[index].bottom + rows[index + 1].top) / 2f
            top to bottom
        }
        val columnStart = if (rtl) barsEnd + gap / 2f else 0f
        val columnEnd = if (rtl) width.toFloat() else column + gap / 2f
        val labelBounds = parts.indices.map { index ->
            val (base, suffix) = parts[index]
            if (base == null) null else {
                val paint = paints[index]
                val x = if (rtl) barsEnd + gap else column - widths[index]
                val baseline = rows[index].bottom
                val ink = Rect().also { paint.getTextBounds(base, 0, base.length, it) }
                val box = RectF(ink).apply { offset(x, baseline) }
                if (suffix != null) {
                    val suffixPaint = TextPaint(paint).apply { textSize *= MobileTypeLabelStyle.SMALL_5GA_SUFFIX_SCALE }
                    val suffixInk = Rect().also { suffixPaint.getTextBounds(suffix, 0, suffix.length, it) }
                    box.union(RectF(suffixInk).apply { offset(x + paint.measureText(base), baseline) })
                }
                val (bandTop, bandBottom) = bands[index]
                RectF(
                    (box.left - INK_PAD).coerceAtLeast(columnStart) / width,
                    (box.top - INK_PAD).coerceAtLeast(bandTop) / PICTURE_HEIGHT,
                    (box.right + INK_PAD).coerceAtMost(columnEnd) / width,
                    (box.bottom + INK_PAD).coerceAtMost(bandBottom) / PICTURE_HEIGHT
                )
            }
        }
        return Labeled(composed, barsLeft / width, (barsLeft + barsWidth) / width, labelBounds)
    }

    private fun drawBars(canvas: Canvas, bars: Picture, left: Float, width: Float) {
        canvas.save()
        canvas.translate(left, 0f)
        canvas.drawPicture(bars, RectF(0f, 0f, max(width, 1f), PICTURE_HEIGHT))
        canvas.restore()
    }
}
