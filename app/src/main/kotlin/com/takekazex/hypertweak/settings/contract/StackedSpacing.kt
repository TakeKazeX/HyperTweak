package com.takekazex.hypertweak.settings.contract

/** User spacing for stacked signal artwork in dp, shared by the settings UI, decoder and renderer. */
object StackedSpacing {
    /** Added to each artwork's own gap between bars; 0 keeps the artwork as drawn. */
    const val DEFAULT_BAR_GAP_DP = 0f
    /** The lower bound keeps a gap even at maximum stacked weight (0.9 stroke). */
    val BAR_GAP_RANGE_DP = -0.8f..2f

    /** Between per-row type labels and the first bar. */
    const val DEFAULT_TYPE_GAP_DP = 2f
    val TYPE_GAP_RANGE_DP = 0f..5f

    /** Stacked icon height as a percent of the host's status-bar icon height. */
    const val DEFAULT_SIZE_PERCENT = 100
    val SIZE_RANGE_PERCENT = 60..130

    /** Transparent space beside the stacked icon; the host lays icons out with no margins. */
    const val DEFAULT_MARGIN_DP = 0f
    val MARGIN_RANGE_DP = 0f..8f

    /** Vertical translation of the stacked holder in dp; negative moves up, positive moves down. */
    const val DEFAULT_VERTICAL_OFFSET_DP = 0f
    val VERTICAL_OFFSET_RANGE_DP = -4f..4f

    /** Layout margins of the standalone type label; negative pulls it towards its neighbours. */
    const val DEFAULT_TYPE_MARGIN_DP = 0f
    val TYPE_MARGIN_RANGE_DP = -4f..8f

    fun size(value: Int): Int = value.coerceIn(SIZE_RANGE_PERCENT)

    fun margin(value: Float): Float =
        value.takeIf(Float::isFinite)?.coerceIn(MARGIN_RANGE_DP) ?: DEFAULT_MARGIN_DP

    fun verticalOffset(value: Float): Float =
        value.takeIf(Float::isFinite)?.coerceIn(VERTICAL_OFFSET_RANGE_DP) ?: DEFAULT_VERTICAL_OFFSET_DP

    fun typeMargin(value: Float): Float =
        value.takeIf(Float::isFinite)?.coerceIn(TYPE_MARGIN_RANGE_DP) ?: DEFAULT_TYPE_MARGIN_DP

    fun barGap(value: Float): Float =
        value.takeIf(Float::isFinite)?.coerceIn(BAR_GAP_RANGE_DP) ?: DEFAULT_BAR_GAP_DP

    fun typeGap(value: Float): Float =
        value.takeIf(Float::isFinite)?.coerceIn(TYPE_GAP_RANGE_DP) ?: DEFAULT_TYPE_GAP_DP
}
