package com.takekazex.hypertweak.hook.rules.downloads

import org.junit.Assert.*
import org.junit.Test

class DownloadFocusTaskPolicyTest {
    @Test fun `network and reason-specific waits keep the active task identity`() {
        val active = DownloadFocusTaskPolicy.splitTag("1:source.app", 42, "source.app")
        assertEquals("1:source.app:42", active)
        assertEquals(active, DownloadFocusTaskPolicy.splitTag("2:source.app", 42, "source.app"))
        assertEquals(active, DownloadFocusTaskPolicy.splitTag("5:503:source.app", 42, "source.app"))
    }

    @Test fun `successful files keep the native completion type and independent identities`() {
        val first = DownloadFocusTaskPolicy.splitTag("3:source.app:success", 42, "source.app")!!
        val second = DownloadFocusTaskPolicy.splitTag("3:source.app:success", 43, "source.app")!!
        assertEquals("3:source.app:success:42", first)
        assertNotEquals(first, second)
        assertTrue(DownloadFocusTaskPolicy.completed(first))
        assertEquals("3", first.substringBefore(':'))
        assertFalse(DownloadFocusTaskPolicy.completed("1:source.app:42"))
    }

}
