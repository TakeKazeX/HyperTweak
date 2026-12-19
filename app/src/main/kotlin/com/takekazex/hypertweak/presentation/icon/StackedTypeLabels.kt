package com.takekazex.hypertweak.presentation.icon

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import com.takekazex.hypertweak.settings.contract.MobileTypeTypography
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

    /**
     * The composed artwork; the bars-only picture fills [barsStart]..[barsEnd] (fractions of the
     * width), so the panel handover can morph the bars alone. [labelBounds] are each label's ink box
     * as fractions of [picture]'s width and height. Boxes of different rows never overlap, so a crop
     * of the tinted holder to one box shows that row's label alone.
     */
    class Labeled(val picture: Picture, val barsStart: Float, val barsEnd: Float, val labelBounds: List<RectF?>)

    data class Style(
        val hideType: Boolean,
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
                sub.networkType?.trim()?.takeIf {
                    it.isNotEmpty() && it.length <= MAX_LABEL_LENGTH && it.none(Char::isISOControl)
                }
            }
        }
    }

    /**
     * The bars [picture] (recorded at [PICTURE_HEIGHT] for the full viewBox) prefixed by a label
     * column. Labels share one cap height and follow the optical centres of the rows.
     * Returns null when no row has a label, so the caller keeps the bars-only artwork.
     */
    fun picture(
        artwork: SignalArtwork,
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
        val box = artwork.viewBox
        val unit = PICTURE_HEIGHT / box.height()
        val rows = artwork.bounds.map { row ->
            RectF(row.left * unit, row.top * unit, row.right * unit, row.bottom * unit)
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            this.typeface = typeface ?: Typeface.create("sans-serif", Typeface.BOLD)
            if (fontVariationSettings != null) this.fontVariationSettings = fontVariationSettings
            textSize = PICTURE_HEIGHT
            typography.applyTo(this)
            val cap = Rect().also { getTextBounds("H", 0, 1, it) }.height()
            val target = if (rows.size == 1) rows.single().height() else PICTURE_HEIGHT * .27f
            textSize *= target * typography.scale / cap
        }
        fun measure() = labels.map { text -> text?.let { NetworkLabel(it, paint, small5Ga) } }
        var runs = measure()
        if (rows.size == 2) {
            val available = rows[1].centerY() - rows[0].centerY() - 2 * INK_PAD
            val tallest = runs.maxOf { it?.ink()?.height() ?: 0f }
            if (tallest > available) {
                paint.textSize *= available / tallest
                runs = measure()
            }
        }
        val column = runs.maxOf { it?.width ?: 0f }
        val barsWidth = box.width() * unit
        val gap = gapFraction.takeIf(Float::isFinite)?.coerceIn(0f, 1f)?.times(PICTURE_HEIGHT) ?: 0f
        // The column takes the start side; the bars keep their outer margin on the end side.
        val barsStart = rows.minOf { it.left }
        val barsEnd = rows.maxOf { it.right }
        val width = ceil(if (rtl) barsEnd + gap + column else column + gap + barsWidth - barsStart)
            .toInt().coerceAtLeast(1)
        val barsLeft = if (rtl) 0f else column + gap - barsStart
        class Placement(val run: NetworkLabel, val x: Float, val baseline: Float, val box: RectF)
        val placements = runs.mapIndexed { index, label ->
            label?.let { run ->
                val x = if (rtl) barsEnd + gap else column - run.width
                val box = run.ink()
                val baseline = rows[index].centerY() - box.centerY()
                box.offset(x, baseline)
                Placement(run, x, baseline, box)
            }
        }
        val composed = Picture().apply {
            val canvas = beginRecording(width, PICTURE_HEIGHT.toInt())
            try {
                drawBars(canvas, bars, barsLeft, barsWidth)
                placements.forEach { it?.run?.draw(canvas, it.x, it.baseline) }
            } finally {
                endRecording()
            }
        }
        val columnStart = if (rtl) barsEnd + gap / 2f else 0f
        val columnEnd = if (rtl) width.toFloat() else column + gap / 2f
        val labelBounds = placements.map { placement ->
            placement?.box?.let {
                RectF(
                    (it.left - INK_PAD).coerceAtLeast(columnStart) / width,
                    (it.top - INK_PAD).coerceAtLeast(0f) / PICTURE_HEIGHT,
                    (it.right + INK_PAD).coerceAtMost(columnEnd) / width,
                    (it.bottom + INK_PAD).coerceAtMost(PICTURE_HEIGHT) / PICTURE_HEIGHT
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
