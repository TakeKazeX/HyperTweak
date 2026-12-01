package com.takekazex.hypertweak.settings.contract

/**
 * Persisted artwork families (shown as HyperOS, iOS and HarmonyOS). Their geometry is generated
 * by `SignalBarArtwork`; [stackedSplitFraction] is the height fraction between the two rows.
 */
enum class SignalArtworkStyle(
    val storedValue: Int,
    val stackedSplitFraction: Float
) {
    HYPEROS3(0, .632f),
    /** Midway between its rows once scaled to HyperOS's height. */
    IOS27(1, .603146f),
    /** Two equal graduated capsule rows; the row gap is centred on y=10 of 20. */
    CAPSULE(2, .5f);

    companion object {
        fun fromStored(value: Int): SignalArtworkStyle =
            entries.firstOrNull { it.storedValue == value } ?: HYPEROS3


    }
}

/** HyperOS's measured gap between bars; every family is generated at it. */
const val REFERENCE_BAR_GAP = 1.771f
