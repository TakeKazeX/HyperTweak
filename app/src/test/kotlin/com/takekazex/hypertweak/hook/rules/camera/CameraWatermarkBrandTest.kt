package com.takekazex.hypertweak.hook.rules.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The brand is injected as a leading `@{logo}` line in the view format, and only when the stock
 * substitution would not already render it (bundled logo brand or an existing token).
 */
class CameraWatermarkBrandTest {
    @Test
    fun `formats already resolving the logo are left alone`() {
        assertNull(CameraWatermarkBrand.formatWithLogoLine("@{logo}\n@{series}", "ACME"))
        assertNull(CameraWatermarkBrand.formatWithLogoLine("@{logo} @{series}", "acme"))
        // A leading token from an earlier injection pass is still an existing token.
        assertNull(CameraWatermarkBrand.formatWithLogoLine("@{logo}\n@{series}", "ACME"))
    }

    @Test
    fun `custom brands get exactly one leading logo line`() {
        assertEquals(
            "@{logo}\n@{series}",
            CameraWatermarkBrand.formatWithLogoLine("@{series}", "ACME"),
        )
        assertEquals(
            "@{logo}\n@{series}",
            CameraWatermarkBrand.formatWithLogoLine("@{series}", "我的品牌"),
        )
        // An empty format still renders the brand line alone after substitution.
        assertEquals(
            "${CameraWatermarkBrand.LOGO_TOKEN}\n",
            CameraWatermarkBrand.formatWithLogoLine("", "ACME"),
        )
    }
}
