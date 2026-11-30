package com.takekazex.hypertweak.settings.contract

/**
 * Persisted artwork families (shown as HyperOS, iOS and HarmonyOS) and geometry of their SVGs.
 * [barGapAdjust] (viewBox units on the 20-unit-high artwork) brings each family's own gap between
 * bars to [REFERENCE_BAR_GAP], HyperOS's, before the user's spacing is added.
 */
enum class SignalSvgStyle(
    val storedValue: Int,
    val stackedSplitFraction: Float,
    val barGapAdjust: Float
) {
    HYPEROS3(0, .632f, 0f),
    /** Drawn with a 2.06-unit gap. */
    IOS27(1, .610455f, REFERENCE_BAR_GAP - 2.06f),
    /** Two equal graduated capsule rows; the row gap is centred on y=10 of 20. Drawn at the reference gap. */
    CAPSULE(2, .5f, 0f);

    companion object {
        fun fromStored(value: Int): SignalSvgStyle =
            entries.firstOrNull { it.storedValue == value } ?: HYPEROS3


    }
}

/** HyperOS's measured gap between bars (both bundled HyperOS artworks). */
const val REFERENCE_BAR_GAP = 1.771f
