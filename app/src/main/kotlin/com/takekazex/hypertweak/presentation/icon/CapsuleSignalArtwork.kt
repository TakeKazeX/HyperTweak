package com.takekazex.hypertweak.presentation.icon

import com.takekazex.hypertweak.settings.contract.REFERENCE_BAR_GAP
import java.util.Locale

/**
 * HyperTweak's Capsule signal artwork, generated from its geometry. Each row holds
 * four bottom-aligned capsules growing from a dot to the full row height, HyperOS's bar gap apart; the two stacked rows
 * are equal and their gap is centred on y=10 of 20 (split fraction .5). Contours use only
 * M/C/V/Z commands, like the bundled artwork, and the ids the renderer validates; user bar spacing
 * is applied afterwards by `SignalSpacing`, as for the bundled families.
 */
object CapsuleSignalArtwork {
    private const val HEIGHT = 20f
    private const val MARGIN = 2.3f
    /** Quarter-circle cubic handle ratio. */
    private const val K = .5523f

    private const val STACKED_BAR = 2.2f
    private const val STACKED_ROW = 6f
    private const val STACKED_TOP_BOTTOM = 9.2f
    private const val STACKED_LOWER_BOTTOM = 16.8f

    private const val SINGLE_BAR = 3f
    private const val SINGLE_TALLEST = 12.4f
    private const val SINGLE_BOTTOM = 16.2f

    fun stacked(): String {
        val gap = REFERENCE_BAR_GAP
        val paths = buildString {
            for ((row, bottom) in listOf(2 to STACKED_LOWER_BOTTOM, 1 to STACKED_TOP_BOTTOM)) {
                for (level in 4 downTo 1) {
                    append(bar("signal_${row}_$level", level, STACKED_BAR, gap, STACKED_ROW, bottom))
                }
            }
        }
        return document("stat_sys_signal_stacked_capsule", width(STACKED_BAR, gap), paths)
    }

    fun single(): String {
        val gap = REFERENCE_BAR_GAP
        val paths = buildString {
            for (level in 4 downTo 1) {
                append(bar("signal_$level", level, SINGLE_BAR, gap, SINGLE_TALLEST, SINGLE_BOTTOM))
            }
        }
        return document("stat_sys_signal_single_capsule", width(SINGLE_BAR, gap), paths)
    }

    private fun width(bar: Float, gap: Float) = 2 * MARGIN + 4 * bar + 3 * gap

    private fun document(id: String, width: Float, paths: String): String {
        val w = format(width)
        return "<svg width=\"$w\" height=\"${format(HEIGHT)}\" viewBox=\"0 0 $w ${format(HEIGHT)}\" fill=\"none\" " +
            "xmlns=\"http://www.w3.org/2000/svg\"><g id=\"$id\">$paths</g></svg>"
    }

    /** Level 1 is a dot; heights grow linearly to [tallest] at level 4. */
    private fun bar(id: String, level: Int, width: Float, gap: Float, tallest: Float, bottom: Float): String {
        val height = width + (tallest - width) * (level - 1) / 3f
        val x = MARGIN + (level - 1) * (width + gap)
        val r = width / 2
        val k = K * r
        val top = bottom - height + r
        val low = bottom - r
        fun p(vararg v: Float) = v.joinToString(" ") { format(it) }
        val d = "M${p(x, top)}C${p(x, top - k, x + r - k, top - r, x + r, top - r)}" +
            "C${p(x + r + k, top - r, x + width, top - k, x + width, top)}V${format(low)}" +
            "C${p(x + width, low + k, x + r + k, low + r, x + r, low + r)}" +
            "C${p(x + r - k, low + r, x, low + k, x, low)}Z"
        return "<path id=\"$id\" d=\"$d\" fill=\"white\"/>"
    }

    private fun format(value: Float): String =
        String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
}
