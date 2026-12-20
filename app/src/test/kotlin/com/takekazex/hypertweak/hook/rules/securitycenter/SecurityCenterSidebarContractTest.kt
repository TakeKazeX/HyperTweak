package com.takekazex.hypertweak.hook.rules.securitycenter

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterSidebarResolver
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class SecurityCenterSidebarContractTest {
    private fun apk(): File {
        val file = System.getenv("SECURITY_CENTER_APK")?.let(::File)
        assumeTrue("Set SECURITY_CENTER_APK for host contracts", file?.isFile == true)
        return file!!
    }
    @Test fun currentHostConnectsSamplingGeometryDrawingAndTouch() {
        val result = SecurityCenterSidebarResolver(DexOperandIndex.fixture(apk().path)).resolve()
        assertEquals(setOf("view", "touch", "draw"), result.keys)
        assertTrue(result.getValue("touch").startsWith(result.getValue("view") + "->"))
        assertTrue(result.getValue("draw").endsWith("->draw(Landroid/graphics/Canvas;)V"))
        println("SIDEBAR_HANDLE_CONTRACT=$result")
    }
}
