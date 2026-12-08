package com.takekazex.hypertweak.hook.rules.backgesture.hooks.systemui

import com.takekazex.hypertweak.hook.rules.backgesture.PredictiveBackPreferences
import org.junit.Test
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class FullscreenBackPolicyTest {
    @Test
    fun defaultImmersiveGestureLeavesTheFirstSwipeToSystemBars() {
        val policy = policyAtDown(
            directBack = PredictiveBackPreferences.DEFAULT_FULLSCREEN_DIRECT_BACK,
        )

        assertFalse(policy.allowsBack)
        assertFalse(policy.directBack)
        assertTrue(policy.yieldToTransientBars)
    }

    @Test
    fun directModeAdmitsTheFirstSwipeAndKeepsBackWhenTransientBarsAppear() {
        val policy = policyAtDown(directBack = true)

        assertTrue(policy.allowsBack)
        assertTrue(policy.directBack)
        assertFalse(policy.yieldToTransientBars)
    }

    private fun policyAtDown(
        flags: Long? = NAV_BAR_HIDDEN,
        hidden: Boolean = true,
        transient: Boolean = false,
        headless: Boolean = false,
        directBack: Boolean = false,
    ) = SystemUiInputPolicyRuntime.FullscreenBackPolicy(flags, hidden, transient, headless, directBack)

    private companion object {
        const val NAV_BAR_HIDDEN = 1L shl 1
        const val IGNORE_BAR_VISIBILITY = 1L shl 17
    }
}
