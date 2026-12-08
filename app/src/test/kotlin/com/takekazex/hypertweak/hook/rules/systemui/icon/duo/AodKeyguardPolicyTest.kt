package com.takekazex.hypertweak.hook.rules.systemui.icon.duo

import com.takekazex.hypertweak.hook.rules.systemui.aod.AodIconSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An AOD battery option never hides the ordinary lock-screen battery. The decision follows the
 * host's own state source (`MiuiFullAodManager.isDozing`).
 */
class AodKeyguardPolicyTest {
    private fun decide(
        phase: AodHostPhase,
        standardDuo: Boolean = false,
        aodCustomized: Boolean = true,
        aodDuo: Boolean = false,
        fullAodRendering: Boolean = true
    ) = AodKeyguardPolicy.decide(phase, standardDuo, aodCustomized, aodDuo, fullAodRendering)

    @Test fun litLockScreenKeepsNativeBatteryForEveryAodOption() {
        listOf(
            Triple(false, false, true),   // battery icon off
            Triple(true, true, false),    // AOD Duo on
            Triple(true, false, true)     // battery icon and percent hidden
        ).forEach { (icon, duo, percent) ->
            val settings = AodIconSettings(icon, duo, percent, false, 2)
            assertTrue(settings.customized)
            val decision = AodKeyguardPolicy.decide(
                phase = AodHostPhase.LIT,
                standardDuo = false,
                aodCustomized = settings.customized,
                aodDuo = settings.duo,
                fullAodRendering = true
            )
            assertEquals(KeyguardRowOwner.NONE, decision.owner)
            assertTrue(decision.keepsNativeRow)
            assertFalse(decision.aodMarksNativeRow)
            assertFalse(decision.holdsCluster)
        }
    }

    @Test fun dozingFlagDecidesBetweenAodAndLitLockScreen() {
        // The real classifier: only a dozing host plus an attached keyguard may own an AOD row.
        assertEquals(AodHostPhase.DOZING, AodKeyguardPolicy.phaseFromDozing(true, keyguardVisible = true))
        assertEquals(AodHostPhase.LIT, AodKeyguardPolicy.phaseFromDozing(false, keyguardVisible = true))
        // Unknown evidence may only resolve to "a lock screen exists", never to "AOD is showing".
        assertEquals(AodHostPhase.LIT, AodKeyguardPolicy.phaseFromDozing(null, keyguardVisible = true))
        // Without the keyguard host nothing may be borrowed.
        assertEquals(AodHostPhase.UNKNOWN, AodKeyguardPolicy.phaseFromDozing(true, keyguardVisible = false))
        assertEquals(AodHostPhase.UNKNOWN, AodKeyguardPolicy.phaseFromDozing(false, keyguardVisible = false))
        assertEquals(AodHostPhase.UNKNOWN, AodKeyguardPolicy.phaseFromDozing(null, keyguardVisible = false))
    }

}
