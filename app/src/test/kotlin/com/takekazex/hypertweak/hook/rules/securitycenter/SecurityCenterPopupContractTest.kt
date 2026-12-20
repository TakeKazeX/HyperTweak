package com.takekazex.hypertweak.hook.rules.securitycenter

import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterPopupResolver
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SidebarPopupPolicy

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class SecurityCenterPopupContractTest {
    @Test fun onlyDolbyTimingMessagesAreSuppressedAndSwitchesRemainIndependent() {
        for (dolby in listOf(false, true)) for (game in listOf(false, true)) {
            val policy = SidebarPopupPolicy(dolby, game)
            assertEquals(dolby, policy.blocksTiming(123, 123))
            assertFalse(policy.blocksTiming(124, 123))
            assertFalse(policy.blocksTiming(null, 123))
            assertFalse(policy.blocksTiming("123", 123))
            assertEquals(game, policy.game)
        }
        assertFalse(SidebarPopupPolicy().blocksTiming(123, 123))
    }

    @Test fun currentApkResolvesConnectedDisplayAndCleanupBoundaries() {
        val apk = System.getenv("SECURITY_CENTER_APK")?.let(::File)
        assumeTrue("Set SECURITY_CENTER_APK for target verification", apk?.isFile == true)
        val result = SecurityCenterPopupResolver(DexOperandIndex.fixture(apk!!.path)).resolve()
        assertEquals(13, result.keys.count { it.startsWith("m.") })
        assertTrue(result.getValue("m.timing").endsWith("(IIILjava/lang/String;Ljava/lang/String;Ljava/util/Map;)V"))
        assertTrue(result.getValue("m.launch").contains("Ljava/util/List;"))
        assertNotEquals(result.getValue("m.launch"), result.getValue("m.launchRender"))
        assertNotEquals(result.getValue("m.wild"), result.getValue("m.wildRender"))
        assertNotEquals(result.getValue("dolbyText"), result.getValue("dolbyLayout"))
        println("SIDEBAR_POPUP_CONTRACT=$result")
    }
}
