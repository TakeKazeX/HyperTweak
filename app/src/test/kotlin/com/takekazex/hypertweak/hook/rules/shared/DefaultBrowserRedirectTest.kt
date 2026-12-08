package com.takekazex.hypertweak.hook.rules.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DefaultBrowserRedirectTest {
    private val view = "android.intent.action.VIEW"
    private fun target(data: String?, pinned: String? = "com.android.browser", action: String? = view) =
        DefaultBrowserRedirect.webTargetUrl(action, data, pinned)

    @Test fun pinnedWebViewsKeepTheirUrl() {
        assertEquals("http://192.168.31.1", target("http://192.168.31.1"))
        assertEquals("https://example.com/a b?q=|", target("https://example.com/a b?q=|"))
        assertEquals("https://m.example.com", target("https://m.example.com", pinned = "com.mi.globalbrowser"))
        assertEquals("https://example.com", target("https://example.com", action = null))
    }

    @Test fun miBrowserLinksAreUnwrappedWhateverThePin() {
        val wrapped = "mibrowser://home?origin=contentextension&web_url=" +
            java.net.URLEncoder.encode("https://example.com/p?x=1&y=中文", Charsets.UTF_8)
        assertEquals("https://example.com/p?x=1&y=中文", target(wrapped, pinned = null))
        assertEquals("https://example.com/p?x=1&y=中文", target(wrapped))
        assertNull(target("mibrowser://home?origin=contentextension&web_url=javascript%3Aalert(1)", pinned = null))
        assertNull(target("mibrowser://home?origin=contentextension", pinned = null))
    }

}
