package com.takekazex.hypertweak.settings.contract

/** Persisted choices only. SignalBarArtwork owns the scaled geometry. */
enum class SignalArtworkStyle(val storedValue: Int) {
    HYPEROS3(0),
    IOS27(1),
    CAPSULE(2);

    companion object {
        fun fromStored(value: Int): SignalArtworkStyle =
            entries.firstOrNull { it.storedValue == value } ?: HYPEROS3


    }
}

/** HyperOS's measured gap between bars; every family is generated at it. */
const val REFERENCE_BAR_GAP = 1.771f
