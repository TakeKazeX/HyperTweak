package com.takekazex.hypertweak.hook.rules.systemui.glass

import com.takekazex.hypertweak.presentation.glass.scaleBlendArrayColors
import com.takekazex.hypertweak.presentation.glass.scaleColorAlpha
import com.takekazex.hypertweak.presentation.glass.scaleGlassParams

import org.junit.Assert.assertEquals
import org.junit.Test

class GlassTunerMathTest {
    @Test
    fun scaleColorAlpha_halvesAlphaPreservingRgb() {
        // 0x59 (89) alpha over #555555; halving gives 44 (0x2C).
        assertEquals(0x2C555555.toInt(), scaleColorAlpha(0x59555555.toInt(), 0.5f))
    }

    @Test
    fun scaleGlassParams_scalesOnlyTransparencyIndices() {
        val params = FloatArray(42) { 0f }
        params[4] = 0.24f // luminanceAmount, must stay
        params[5] = 1.4f // saturation, must stay
        params[7] = 0.3f // darker
        params[14] = 0.1f // inner.color alpha
        params[15] = 0.2f // colorWhite
        params[23] = 1.2f // reflect.lighten
        params[24] = 1.0f // reflect.strength
        params[29] = 0.7f // directionalLight.colorWhite
        params[32] = 4.0f // refract.ior, must stay

        val scaled = scaleGlassParams(params, 0.5f, 1f)
        assertEquals(0.15f, scaled[7], 1e-6f)
        assertEquals(0.05f, scaled[14], 1e-6f)
        assertEquals(0.1f, scaled[15], 1e-6f)
        assertEquals(0.6f, scaled[23], 1e-6f)
        assertEquals(0.5f, scaled[24], 1e-6f)
        assertEquals(0.35f, scaled[29], 1e-6f)
        assertEquals(0.24f, scaled[4], 1e-6f)
        assertEquals(1.4f, scaled[5], 1e-6f)
        assertEquals(4.0f, scaled[32], 1e-6f)
        // Original untouched.
        assertEquals(0.3f, params[7], 1e-6f)
    }

    @Test
    fun scaleBlendArrayColors_appliesAlphaAndLightness() {
        val original = intArrayOf(0x5C292929.toInt(), 100, 0x61FFFFFF.toInt(), 106)
        val scaled = scaleBlendArrayColors(original, 0.5f, 1.25f)
        // alpha 0x5C * 0.5 = 46 = 0x2E; rgb 0x29 -> 41 + (255-41)*0.25 = 94 = 0x5E
        assertEquals(0x2E5E5E5E.toInt(), scaled[0])
        assertEquals(100, scaled[1])
        // alpha 0x61 * 0.5 = 48 = 0x30; rgb 0xFF stays 0xFF
        assertEquals(0x30FFFFFF.toInt(), scaled[2])
        assertEquals(106, scaled[3])
        // Original untouched.
        assertEquals(0x5C292929.toInt(), original[0])
    }

}
