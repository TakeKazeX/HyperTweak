package com.takekazex.hypertweak.hook.rules.securitycenter.battery

import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import kotlin.math.abs
import kotlin.math.roundToInt

/** Computes battery health percentage according to the selected algorithm. */
internal object BatteryHealthPercentCalculator {
    data class Inputs(
        val dual: Boolean = false,
        val fg1Soh: Int? = null,
        val fg2Soh: Int? = null,
        val batterySoh: Int? = null,
        val fg1Design: Double? = null,
        val fg2Design: Double? = null,
        val fg1ChargerFull: Double? = null,
        val fg2ChargerFull: Double? = null,
        val chargeFull: Double? = null,
        val chargeFullDesign: Double? = null,
    )

    fun calculate(algorithm: Int, inputs: Inputs): Int? = when (algorithm) {
        PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_OFFICIAL -> null
        PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_RAW_SOH -> rawSoh(inputs)
        PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_CHARGE_FULL -> chargeFullRatio(inputs)
        PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_FCC -> fccRatio(inputs) ?: chargeFullRatio(inputs)
        else -> null
    }

    private fun rawSoh(inputs: Inputs): Int? {
        val fg1 = inputs.fg1Soh?.takeIf { it in 0..100 }
        val fg2 = inputs.fg2Soh?.takeIf { it in 0..100 }
        if (inputs.dual && fg1 != null && fg2 != null) {
            val w1 = primaryWeight(inputs)
            if (w1 != null) return (fg1 * w1 + fg2 * (1.0 - w1)).roundToInt().coerceIn(0, 100)
        }
        return fg1 ?: inputs.batterySoh?.takeIf { it in 0..100 }
    }

    private fun chargeFullRatio(inputs: Inputs): Int? {
        val full = positiveMah(inputs.chargeFull) ?: return null
        val design = positiveMah(inputs.chargeFullDesign) ?: return null
        return percent(full, design)
    }

    private fun fccRatio(inputs: Inputs): Int? {
        val fcc1 = positiveMah(inputs.fg1ChargerFull) ?: return null
        val design1 = positiveMah(inputs.fg1Design) ?: positiveMah(inputs.chargeFullDesign)
        if (inputs.dual) {
            val fcc2 = positiveMah(inputs.fg2ChargerFull)
            val d1 = positiveMah(inputs.fg1Design)
            val d2 = positiveMah(inputs.fg2Design)
            if (fcc2 != null && d1 != null && d2 != null) {
                return percent(fcc1 + fcc2, d1 + d2)
            }
        }
        val design = design1 ?: return null
        return percent(fcc1, design)
    }

    private fun primaryWeight(inputs: Inputs): Double? {
        val d1 = positiveMah(inputs.fg1Design) ?: return null
        val d2 = positiveMah(inputs.fg2Design) ?: return null
        return d1 / (d1 + d2)
    }

    private fun positiveMah(raw: Double?): Double? {
        val value = raw?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        return if (abs(value) > 100_000.0) value / 1000.0 else value
    }

    private fun percent(actual: Double, design: Double): Int =
        ((actual / design) * 100.0).roundToInt().coerceIn(0, 100)
}
