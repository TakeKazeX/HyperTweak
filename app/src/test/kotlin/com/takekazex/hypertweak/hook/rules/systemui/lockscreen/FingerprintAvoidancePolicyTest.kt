package com.takekazex.hypertweak.hook.rules.systemui.lockscreen

import org.junit.Assert.*
import org.junit.Test

class FingerprintAvoidancePolicyTest {
    private val normal = FingerprintAvoidancePolicy.Geometry(
        normalPadding = 8, fingerprintPadding = 20, remoteViewY = 0, indicationTop = 2300,
        hasUnderDisplaySensor = true, fingerprintY = 2000, fingerprintOffset = 10,
        lowPosition = false, numberHeight = 30, numberPadding = 10
    )
    @Test fun alwaysAvoidUsesNativeSensorAndOffsetBranchWithoutChangingEnrollment() {
        assertEquals(1990, FingerprintAvoidancePolicy.bottom(2, normal))
        assertEquals(1970, FingerprintAvoidancePolicy.bottom(2, normal.copy(fingerprintOffset = -30)))
        assertEquals(1980, FingerprintAvoidancePolicy.bottom(2, normal.copy(fingerprintOffset = -20)))
        assertEquals(2292, FingerprintAvoidancePolicy.bottom(2, normal.copy(hasUnderDisplaySensor = false)))
    }
    @Test fun lowPositionReservesTheLiveNumberBoundsOnlyForFingerprintAvoidance() {
        assertEquals(1950, FingerprintAvoidancePolicy.bottom(2, normal.copy(lowPosition = true)))
        assertEquals(1930, FingerprintAvoidancePolicy.bottom(2, normal.copy(lowPosition = true, numberHeight = 50)))
        assertEquals(2292, FingerprintAvoidancePolicy.bottom(1, normal.copy(lowPosition = true)))
    }
}
