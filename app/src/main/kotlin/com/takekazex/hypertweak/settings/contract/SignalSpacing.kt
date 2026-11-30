package com.takekazex.hypertweak.settings.contract

import java.util.Locale

/**
 * Bar spacing for every signal artwork family: bar `n` (1..4) of each row moves right by
 * `(n - 1) * delta` and the canvas widens by `3 * delta`, so bar widths, heights, row split and
 * level ids stay intact. Only absolute M/C/H/V/Z contours (all bundled and generated artwork)
 * are rewritten; any other path data leaves the source unchanged.
 */
object SignalSpacing {
    private val barPath = Regex("""<path\b[^<>]*\bid="signal_(?:[12]_)?([1-4])"[^<>]*/>""")
    private val pathData = Regex("""\sd="([^"]*)"""")
    private val tokens = Regex("""[A-Za-z]|[-+]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][-+]?\d+)?""")
    private val svgTag = Regex("""<svg\b[^<>]*>""")
    private val widthAttr = Regex("""(\swidth=")([^"]*)(")""")
    private val viewBoxAttr = Regex("""(\sviewBox=")([^"]*)(")""")

    /**
     * Widens each gap by [heightFraction] of the viewBox height plus [extraUnits] viewBox units;
     * zero, non-finite or unsupported input returns [source] unchanged.
     */
    fun apply(source: String, heightFraction: Float, extraUnits: Float = 0f): String {
        if (!heightFraction.isFinite() || !extraUnits.isFinite() || heightFraction == 0f && extraUnits == 0f) return source
        val box = svgTag.find(source)?.value?.let { viewBoxAttr.find(it) }?.groupValues?.get(2)?.trim()
            ?.split(Regex("[\\s,]+"))?.mapNotNull(String::toFloatOrNull)?.takeIf { it.size == 4 } ?: return source
        val delta = heightFraction * box[3] + extraUnits
        var valid = true
        val shifted = barPath.replace(source) { bar ->
            val level = bar.groupValues[1].toInt()
            pathData.replace(bar.value) { data ->
                val moved = shift(data.groupValues[1], (level - 1) * delta)
                if (moved == null) { valid = false; data.value } else " d=\"$moved\""
            }
        }
        if (!valid) return source
        val svg = svgTag.find(shifted) ?: return source
        val viewBox = viewBoxAttr.find(svg.value)?.groupValues?.get(2)?.trim()?.split(Regex("[\\s,]+"))
            ?.mapNotNull(String::toFloatOrNull)?.takeIf { it.size == 4 } ?: return source
        val width = widthAttr.find(svg.value)?.groupValues?.get(2)?.toFloatOrNull() ?: return source
        val grow = 3 * delta
        if (viewBox[2] + grow <= 0f || width + grow * width / viewBox[2] <= 0f) return source
        val tag = svg.value
            .replace(viewBoxAttr) { "${it.groupValues[1]}${format(viewBox[0])} ${format(viewBox[1])} " +
                "${format(viewBox[2] + grow)} ${format(viewBox[3])}${it.groupValues[3]}" }
            .replace(widthAttr) { "${it.groupValues[1]}${format(width + grow * width / viewBox[2])}${it.groupValues[3]}" }
        return shifted.replaceRange(svg.range, tag)
    }

    /** Shifts every x operand of an absolute M/C/H/V/Z contour; null for any other command. */
    private fun shift(data: String, dx: Float): String? {
        val parts = tokens.findAll(data).map { it.value }.toList()
        val out = StringBuilder()
        var command = ' '
        var operand = 0
        for (part in parts) {
            if (part[0].isLetter()) {
                command = part[0]
                if (command !in "MCHVZ") return null
                operand = 0
                out.append(part)
                continue
            }
            val value = part.toFloatOrNull() ?: return null
            val isX = when (command) {
                'M', 'C' -> operand % 2 == 0
                'H' -> true
                'V' -> false
                else -> return null
            }
            if (out.isNotEmpty() && !out.last().isLetter()) out.append(' ')
            out.append(format(if (isX) value + dx else value))
            operand++
        }
        return out.toString()
    }

    private fun format(value: Float): String =
        String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.').let { if (it == "-0") "0" else it }
}
