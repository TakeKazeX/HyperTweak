package com.takekazex.hypertweak.hook.rules.systemui.icon.duo

import org.junit.Assert.assertEquals
import org.junit.Test

class AodKeyguardPolicyTest {
    private fun aodOwner(standardDuo: Boolean, customized: Boolean) = AodKeyguardPolicy.decide(
        AodHostPhase.DOZING, standardDuo, customized, aodDuo = false, fullAodRendering = true
    ).owner

    @Test
    fun fullAodRowIsOwnedOnlyWhenAFeatureNeedsIt() {
        assertEquals(KeyguardRowOwner.NONE, aodOwner(standardDuo = false, customized = false))
        assertEquals(KeyguardRowOwner.AOD_NATIVE, aodOwner(standardDuo = false, customized = true))
        assertEquals(KeyguardRowOwner.AOD_NATIVE, aodOwner(standardDuo = true, customized = false))
    }
}
