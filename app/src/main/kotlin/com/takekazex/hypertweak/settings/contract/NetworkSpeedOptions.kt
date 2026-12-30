package com.takekazex.hypertweak.settings.contract

/** Arrangement of the speed; entries are in stored order. */
enum class NetworkSpeedLayout {
    /** The host's own: the number above its unit. */
    SYSTEM,
    /** Number and unit on one line. */
    SINGLE_ROW,
    /** Upload above download. */
    DUAL_ROW
}

/** Speed shown by the layouts with one value; entries are in stored order. */
enum class NetworkSpeedContent { TOTAL, DOWNLOAD, UPLOAD }

/** Arrow beside a speed with a direction; entries are in stored order. */
enum class NetworkSpeedArrow { LINE, TRIANGLE, TRIANGLE_IDLE_OUTLINE, CHEVRON, NONE }

/** Fraction digits by magnitude (below 10, below 100, above); entries are in stored order. */
enum class NetworkSpeedPrecision(val small: Int, val medium: Int) {
    /** The host's own format: 1.23, 12.3, 123. */
    THREE_DIGITS(2, 1),
    ONE_DECIMAL(1, 1),
    INTEGER(0, 0)
}

/** Text after the K or M prefix; entries are in stored order. */
enum class NetworkSpeedUnit(val suffix: String) { BYTES_PER_SECOND("B/s"), BYTES("B"), PREFIX(""), PREFIX_PER_SECOND("/s") }

/** Status-bar connection speed. The defaults leave the host's display untouched. */
data class NetworkSpeedOptions(
    val layout: NetworkSpeedLayout = NetworkSpeedLayout.SYSTEM,
    /** Ignored by [NetworkSpeedLayout.DUAL_ROW], which shows both directions. */
    val content: NetworkSpeedContent = NetworkSpeedContent.TOTAL,
    /** Text size of the module's layouts; see [textScale]. */
    val textSizePercent: Int = DEFAULT_TEXT_SIZE_PERCENT,
    /** Distance between the two rows, relative to the host's own for the text size. */
    val rowSpacingPercent: Int = DEFAULT_ROW_SPACING_PERCENT,
    /** `wght` axis value of the module's layouts; [DEFAULT_WEIGHT] keeps the host's own font. */
    val weight: Int = DEFAULT_WEIGHT,
    val arrow: NetworkSpeedArrow = NetworkSpeedArrow.LINE,
    val precision: NetworkSpeedPrecision = NetworkSpeedPrecision.THREE_DIGITS,
    val unit: NetworkSpeedUnit = NetworkSpeedUnit.BYTES_PER_SECOND,
    val hideSlow: Boolean = false,
    val slowThresholdKb: Int = DEFAULT_THRESHOLD_KB,
    /** Seconds between samples; 0 keeps the host's 4 s. */
    val intervalSeconds: Int = 0,
) {
    val dualRow: Boolean get() = layout == NetworkSpeedLayout.DUAL_ROW
    /** The module restyles the host's text views. */
    val restyles: Boolean get() = layout != NetworkSpeedLayout.SYSTEM
    /** A total has no direction to point at. */
    val hasArrow: Boolean get() = dualRow || layout == NetworkSpeedLayout.SINGLE_ROW && content != NetworkSpeedContent.TOTAL
    /** Text size relative to the host's 7 dp number, which is small because it shares the height with its unit. */
    val textScale: Float get() = textSizePercent / 100f * if (layout == NetworkSpeedLayout.SINGLE_ROW) SINGLE_ROW_SCALE else 1f
    /** The module writes the text itself; otherwise only the sampling interval may differ. */
    val ownsText: Boolean get() = restyles || content != NetworkSpeedContent.TOTAL || hideSlow ||
        precision != NetworkSpeedPrecision.THREE_DIGITS || unit != NetworkSpeedUnit.BYTES_PER_SECOND
    val active: Boolean get() = ownsText || intervalSeconds != 0

    /** The one speed shown outside [NetworkSpeedLayout.DUAL_ROW]. */
    fun shown(upload: Long, download: Long): Long = when (content) {
        NetworkSpeedContent.TOTAL -> upload + download
        NetworkSpeedContent.DOWNLOAD -> download
        NetworkSpeedContent.UPLOAD -> upload
    }

    /** Judges what is shown; dual rows hide together, only once both directions are slow. */
    fun isSlow(upload: Long, download: Long): Boolean {
        if (!hideSlow) return false
        val threshold = slowThresholdKb * 1024L
        return if (dualRow) upload < threshold && download < threshold else shown(upload, download) < threshold
    }

    companion object {
        const val DEFAULT_TEXT_SIZE_PERCENT = 100
        /** At the upper end either layout still fits the 20 dp status-bar icon height. */
        val TEXT_SIZE_RANGE_PERCENT = 70..130
        private const val SINGLE_ROW_SCALE = 1.5f
        const val DEFAULT_ROW_SPACING_PERCENT = 100
        /** Digits neither touch at the lower end nor leave the icon height at the upper end with the default text size. */
        val ROW_SPACING_RANGE_PERCENT = 70..130
        /** What the host's `mipro-bold` resolves to on the MiSans `wght` axis. */
        const val DEFAULT_WEIGHT = 630
        /** The whole MiSans axis; values beyond it change nothing. */
        val WEIGHT_RANGE = 150..700
        const val DEFAULT_THRESHOLD_KB = 10
        val THRESHOLD_RANGE_KB = 1..100
        val INTERVAL_RANGE = 0..3
    }
}
