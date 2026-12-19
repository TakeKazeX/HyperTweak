package com.takekazex.hypertweak.settings.contract

/** User start spacing for the Duo three-in-one icon, shared by settings, preview and renderer. */
object DuoSpacing {
    /** Space before the Duo icon in dp; matches the previous 4 dp start padding. */
    const val DEFAULT_MARGIN_START_DP = 4f
    val MARGIN_START_RANGE_DP = -4f..12f

    fun marginStart(value: Float): Float =
        value.takeIf(Float::isFinite)?.coerceIn(MARGIN_START_RANGE_DP) ?: DEFAULT_MARGIN_START_DP
}
