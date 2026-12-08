package com.takekazex.hypertweak.hook.rules.aicr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AicrCopyDirectBrowserPolicyTest {
    @Test
    fun normalizeHttpUrlAddsHttpsToBareHostAndKeepsPath() {
        assertEquals(
            "https://example.com/path?q=copy#top",
            AicrCopyDirectBrowserPolicy.normalizeHttpUrl("  example.com/path?q=copy#top  ")
        )
    }

    @Test
    fun normalizeHttpUrlRejectsNonWebAndHostlessInputs() {
        assertNull(AicrCopyDirectBrowserPolicy.normalizeHttpUrl("mailto:user@example.com"))
        assertNull(AicrCopyDirectBrowserPolicy.normalizeHttpUrl("ftp://example.com/file"))
        assertNull(AicrCopyDirectBrowserPolicy.normalizeHttpUrl("https://"))
        assertNull(AicrCopyDirectBrowserPolicy.normalizeHttpUrl("  "))
    }

}
