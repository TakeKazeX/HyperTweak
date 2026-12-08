package com.takekazex.hypertweak.hook.rules.systemui.freeform

import org.junit.Assert.assertEquals
import org.junit.Test

class FreeformBlurMathTest {
    @Test
    fun blurRadius_zeroWithVisibleIconIsDerivedFromIconAlpha() {
        assertEquals(100f, freeformBlurRadius(0f, 1f), 0f)
        assertEquals(50f, freeformBlurRadius(0f, 0.5f), 0f)
    }

    @Test
    fun darkAlpha_neverDarkensWhenAnExplicitScrimExists() {
        // An explicit scrim from Folme must survive untouched even with a visible icon.
        assertEquals(0.6f, freeformDarkAlpha(0.6f, 0f, 1f), 0f)
    }

}
