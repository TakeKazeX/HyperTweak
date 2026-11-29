package com.takekazex.hypertweak.util.device

import java.util.Locale

/**
 * Display-only commercial names for `Build.SOC_MODEL`. The system exposes no marketing name
 * (HyperOS Settings only shows core count and peak frequency), so this is the one place the device
 * page uses a lookup table. It is never used to select behavior. A model that is missing, or whose
 * part number covers several retail names, shows every candidate or nothing at all; it never guesses.
 * Scope: SoCs that ship with or can be updated to HyperOS 3+ (Android 16+).
 */
internal object SocCommercialNames {
    private val names = mapOf(
        // Qualcomm Snapdragon
        "SM8850" to "Snapdragon 8 Elite Gen 5",
        "SM8845" to "Snapdragon 8 Gen 5",
        "SM8750" to "Snapdragon 8 Elite",
        "SM8735" to "Snapdragon 8s Gen 4",
        "SM8650" to "Snapdragon 8 Gen 3",
        "SM8635" to "Snapdragon 8s Gen 3",
        "SM8550" to "Snapdragon 8 Gen 2",
        "SM8475" to "Snapdragon 8+ Gen 1",
        "SM8450" to "Snapdragon 8 Gen 1",
        "SM7675" to "Snapdragon 7+ Gen 3",
        "SM7635" to "Snapdragon 7s Gen 3",
        "SM7550" to "Snapdragon 7 Gen 3",
        "SM7475" to "Snapdragon 7+ Gen 2",
        "SM7435" to "Snapdragon 7s Gen 2",
        "SM6475" to "Snapdragon 6 Gen 3",
        "SM6450" to "Snapdragon 6 Gen 1",
        "SM6375" to "Snapdragon 695",
        "SM4635" to "Snapdragon 4s Gen 2",
        "SM4450" to "Snapdragon 4 Gen 2",
        // MediaTek Dimensity: one part number covers the base and the boosted retail bins.
        "MT6993" to "Dimensity 9500",
        "MT6991" to "Dimensity 9400 / 9400+",
        "MT6989" to "Dimensity 9300 / 9300+",
        "MT6899" to "Dimensity 8400 / 8400-Ultra",
        "MT6897" to "Dimensity 8300 / 8300-Ultra",
        "MT6886" to "Dimensity 7200 / 7200-Ultra",
        "MT6878" to "Dimensity 7300 / 7300-Ultra",
    )

    /** `SM8850`, `sm8850` and `SM8850-AC` all resolve; anything unknown returns null. */
    fun of(model: String?): String? = model?.trim()?.uppercase(Locale.ROOT)?.substringBefore('-')?.let(names::get)
}
