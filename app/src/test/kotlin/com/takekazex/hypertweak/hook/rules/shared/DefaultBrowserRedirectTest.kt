package com.takekazex.hypertweak.hook.rules.shared

import com.takekazex.hypertweak.hook.bootstrap.HookStep
import com.takekazex.hypertweak.hook.bootstrap.PackageHookPlan
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test fun otherPackagesActionsAndSchemesStayNative() {
        assertNull(target("https://example.com", pinned = null))
        assertNull(target("https://example.com", pinned = "com.android.chrome"))
        assertNull(target("https://example.com", action = "android.intent.action.SEND"))
        assertNull(target("market://details?id=com.android.browser"))
        assertNull(target("http://"))
        assertNull(target(""))
    }

    @Test fun miBrowserLinksAreUnwrappedWhateverThePin() {
        val wrapped = "mibrowser://home?origin=contentextension&web_url=" +
            java.net.URLEncoder.encode("https://example.com/p?x=1&y=中文", Charsets.UTF_8)
        assertEquals("https://example.com/p?x=1&y=中文", target(wrapped, pinned = null))
        assertEquals("https://example.com/p?x=1&y=中文", target(wrapped))
        assertNull(target("mibrowser://home?origin=contentextension&web_url=javascript%3Aalert(1)", pinned = null))
        assertNull(target("mibrowser://home?origin=contentextension", pinned = null))
    }

    @Test fun screenTextWithoutSchemeOpensAsHttp() {
        fun wrapped(text: String) = "mibrowser://home?origin=contentextension&web_url=" +
            java.net.URLEncoder.encode(text, Charsets.UTF_8)
        assertEquals("http://www.example.com", target(wrapped("www.example.com"), pinned = null))
        assertEquals("http://example.com.cn:8080/a?b=1", target(wrapped("example.com.cn:8080/a?b=1"), pinned = null))
        assertEquals("http://192.168.31.1/", target(wrapped("192.168.31.1/"), pinned = null))
        assertEquals("http://例子.中国/路径", target(wrapped("例子.中国/路径"), pinned = null))
        listOf("mailto:a@example.com", "user@example.com", "tel:10086", "javascript:alert(1)", "localhost",
            "example", "example.com:abc", "-bad.com", "file:///sdcard/a.html").forEach {
            assertNull(it, target(wrapped(it), pinned = null))
        }
        // A bare host is only trusted inside the mibrowser wrapper, never as a pinned view's data.
        assertNull(target("www.example.com"))
    }

    @Test fun eachHostInstallsItsHookerAndReceivesItsSwitch() {
        fun names(pkg: String, process: String = pkg) =
            PackageHookPlan.steps(pkg, process).filterIsInstance<HookStep.Install<*>>().map { it.target.simpleName }
        val cases = mapOf(
            "com.miui.mishare.connectivity" to ("MiShareBrowserHooker" to PlatformSettingsKeys.KEY_MISHARE_DEFAULT_BROWSER),
            "com.miui.contentextension" to ("TaplusBrowserHooker" to PlatformSettingsKeys.KEY_TAPLUS_DEFAULT_BROWSER),
            "com.miui.voiceassist" to ("XiaoaiBrowserHooker" to PlatformSettingsKeys.KEY_XIAOAI_SCREEN_DEFAULT_BROWSER),
            "com.android.settings" to ("RouterAdminBrowserHooker" to PlatformSettingsKeys.KEY_ROUTER_ADMIN_DEFAULT_BROWSER),
            "com.android.quicksearchbox" to ("QsbBrowserHooker" to PlatformSettingsKeys.KEY_QSB_DEFAULT_BROWSER),
        )
        cases.forEach { (pkg, expected) ->
            assertTrue(pkg, expected.first in names(pkg))
            assertTrue(pkg, RuntimeSettingsGroups.owns(pkg, expected.second))
        }
        assertTrue(RuntimeSettingsGroups.owns("com.miui.voiceassist", PlatformSettingsKeys.KEY_XIAOAI_RECOMMEND_DEFAULT_BROWSER))
        assertTrue("RouterAdminBrowserHooker" !in names("com.android.settings", "com.android.settings:remote"))
        assertTrue("QsbBrowserHooker" !in names("com.android.quicksearchbox", "com.android.quicksearchbox:ApplicationsProvider"))
        assertTrue(names("com.android.quicksearchbox").containsAll(listOf("QsbEngineHooker", "QsbEngineRefreshHooker")))
        assertTrue(names("com.android.quicksearchbox", "com.android.quicksearchbox:ApplicationsProvider").isEmpty())
        listOf(PlatformSettingsKeys.KEY_QSB_EXTRA_ENGINES, PlatformSettingsKeys.KEY_QSB_BLOCK_ENGINE_REFRESH).forEach {
            assertTrue(it, RuntimeSettingsGroups.owns("com.android.quicksearchbox", it))
        }
    }
}
