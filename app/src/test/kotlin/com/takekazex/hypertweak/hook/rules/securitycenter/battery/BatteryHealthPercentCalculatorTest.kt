package com.takekazex.hypertweak.hook.rules.securitycenter.battery

import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryHealthPercentCalculatorTest {

    @Test
    fun calculatesSingleBatteryModesFromRealDeviceShape() {
        val inputs = BatteryHealthPercentCalculator.Inputs(
            dual = false,
            fg1Soh = 97,
            fg1Design = 7_560_000.0,
            fg1ChargerFull = 6_734_000.0,
            chargeFull = 7_352_000.0,
            chargeFullDesign = 7_560_000.0,
        )

        assertNull(
            BatteryHealthPercentCalculator.calculate(
                PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_OFFICIAL,
                inputs,
            )
        )
        assertEquals(
            97,
            BatteryHealthPercentCalculator.calculate(
                PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_RAW_SOH,
                inputs,
            )
        )
        assertEquals(
            97,
            BatteryHealthPercentCalculator.calculate(
                PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_CHARGE_FULL,
                inputs,
            )
        )
        assertEquals(
            89,
            BatteryHealthPercentCalculator.calculate(
                PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_FCC,
                inputs,
            )
        )
    }

    @Test
    fun weightsDualBatteryAndFallsBackWhenFccUnavailable() {
        val dualInputs = BatteryHealthPercentCalculator.Inputs(
            dual = true,
            fg1Soh = 96,
            fg2Soh = 88,
            fg1Design = 3_000_000.0,
            fg2Design = 2_000_000.0,
            fg1ChargerFull = 2_700_000.0,
            fg2ChargerFull = 1_700_000.0,
        )
        assertEquals(
            93,
            BatteryHealthPercentCalculator.calculate(
                PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_RAW_SOH,
                dualInputs,
            )
        )
        assertEquals(
            88,
            BatteryHealthPercentCalculator.calculate(
                PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_FCC,
                dualInputs,
            )
        )

        val noFccInputs = BatteryHealthPercentCalculator.Inputs(
            chargeFull = 4_600_000.0,
            chargeFullDesign = 5_000_000.0,
        )
        assertEquals(
            92,
            BatteryHealthPercentCalculator.calculate(
                PlatformSettingsKeys.SECURITY_CENTER_BATTERY_HEALTH_FCC,
                noFccInputs,
            )
        )
    }
}
