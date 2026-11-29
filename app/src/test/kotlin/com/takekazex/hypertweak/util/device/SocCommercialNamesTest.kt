package com.takekazex.hypertweak.util.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SocCommercialNamesTest {
    @Test fun `model lookups ignore case and variant suffix and reject unknown parts`() {
        assertEquals("Snapdragon 8 Elite Gen 5", SocCommercialNames.of("SM8850"))
        assertEquals("Snapdragon 8 Elite Gen 5", SocCommercialNames.of(" sm8850-ac "))
        assertNull(SocCommercialNames.of("SM9999"))
        assertNull(SocCommercialNames.of(""))
        assertNull(SocCommercialNames.of(null))
    }
}
