package com.takekazex.hypertweak.settings.contract

/** Arrow beside each dual-row speed; entries are in stored order. */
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
    val dualRow: Boolean = false,
    /** Two-row text size relative to the host's number text. */
    val textSizePercent: Int = DEFAULT_TEXT_SIZE_PERCENT,
    /** Two-row `wght` axis value; [DEFAULT_WEIGHT] keeps the host's own font. */
    val weight: Int = DEFAULT_WEIGHT,
    val arrow: NetworkSpeedArrow = NetworkSpeedArrow.LINE,
    val precision: NetworkSpeedPrecision = NetworkSpeedPrecision.THREE_DIGITS,
    val unit: NetworkSpeedUnit = NetworkSpeedUnit.BYTES_PER_SECOND,
    val hideSlow: Boolean = false,
    val slowThresholdKb: Int = DEFAULT_THRESHOLD_KB,
    /** Seconds between samples; 0 keeps the host's 4 s. */
    val intervalSeconds: Int = 0,
) {
    /** The module writes the text itself; otherwise only the sampling interval may differ. */
    val ownsText: Boolean get() = dualRow || hideSlow || precision != NetworkSpeedPrecision.THREE_DIGITS ||
        unit != NetworkSpeedUnit.BYTES_PER_SECOND
    val active: Boolean get() = ownsText || intervalSeconds != 0

    /** Dual rows hide together, only once both directions are slow. */
    fun isSlow(upload: Long, download: Long): Boolean {
        if (!hideSlow) return false
        val threshold = slowThresholdKb * 1024L
        return if (dualRow) upload < threshold && download < threshold else upload + download < threshold
    }

    companion object {
        const val DEFAULT_TEXT_SIZE_PERCENT = 100
        /** At the upper end both rows still fit the 20 dp status-bar icon height. */
        val TEXT_SIZE_RANGE_PERCENT = 70..130
        /** What the host's `mipro-bold` resolves to on the MiSans `wght` axis. */
        const val DEFAULT_WEIGHT = 630
        /** The whole MiSans axis; values beyond it change nothing. */
        val WEIGHT_RANGE = 150..700
        const val DEFAULT_THRESHOLD_KB = 10
        val THRESHOLD_RANGE_KB = 1..100
        val INTERVAL_RANGE = 0..3
    }
}
