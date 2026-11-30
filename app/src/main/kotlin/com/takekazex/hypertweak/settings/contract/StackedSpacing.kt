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

    fun barGap(value: Float): Float =
        value.takeIf(Float::isFinite)?.coerceIn(BAR_GAP_RANGE_DP) ?: DEFAULT_BAR_GAP_DP

    fun typeGap(value: Float): Float =
        value.takeIf(Float::isFinite)?.coerceIn(TYPE_GAP_RANGE_DP) ?: DEFAULT_TYPE_GAP_DP
}
