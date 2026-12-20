package com.takekazex.hypertweak.hook.rules.securitycenter

import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterDockHost
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterDockResolver
import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class SecurityCenterDockContractTest {
    @Test fun executingProcessMatchesCurrentManifestInsteadOfAssumingTheMainProcess() {
        val apk = System.getenv("SECURITY_CENTER_APK")?.let(::File)
        val aapt = System.getenv("SECURITY_CENTER_AAPT2")?.let(::File)
        assumeTrue(apk?.isFile == true && aapt?.isFile == true)
        val process = ProcessBuilder(aapt!!.path, "dump", "xmltree", apk!!.path, "--file", "AndroidManifest.xml").start()
        val manifest = process.inputStream.bufferedReader().readText()
        assertEquals(0, process.waitFor())
        val service = manifest.split("E: service (line=").single { it.contains("\"com.miui.gamebooster.service.DockWindowManagerService\"") }
        val declared = service.lineSequence().first { it.contains("android:process") }.substringAfter("=\"").substringBefore('"')
        assertEquals(SecurityCenterDockHost.PROCESS, if (declared.startsWith(':')) SecurityCenterDockHost.PACKAGE + declared else declared)
    }
    @Test fun installedApkResolvesCompleteConnectedContract() {
        val apk = System.getenv("SECURITY_CENTER_APK")?.let(::File)
        assumeTrue("Set SECURITY_CENTER_APK to run current-image verification", apk?.isFile == true)
        val result = SecurityCenterDockResolver(DexOperandIndex.fixture(apk!!.path)).resolve()
        assertTrue(result.getValue("m.append").endsWith("(Landroid/content/Context;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/util/List;I)V"))
        assertNotEquals(result.getValue("f.apps"), result.getValue("f.pinned"))
        assertTrue(result.getValue("callers").lines().size >= 3)
        println("DOCK_CONTRACT=$result")
    }
    @Test fun editorContractIncludesBothModelsAndTheRendererThatConsumesTheirState() {
        val apk = System.getenv("SECURITY_CENTER_APK")?.let(::File)
        assumeTrue(apk?.isFile == true)
        val targets = SecurityCenterDockResolver(DexOperandIndex.fixture(apk!!.path)).resolve()
        assertNotEquals(targets.getValue("m.editState0"), targets.getValue("m.editState1"))
        assertEquals(targets.getValue("f.pinnable").substringBefore("->"), targets.getValue("f.unpinnable").substringBefore("->"))
        assertEquals(targets.getValue("m.holderUpdate").substringBefore("->"), targets.getValue("f.holderModel").substringBefore("->"))
        assertTrue(targets.getValue("m.editorTransition").endsWith("(Ljava/lang/Object;)Ljava/lang/Object;"))
    }
    @Test fun capacityContractFindsTheNativeSetAndNotifyingAppendOnTheSameAdapter() {
        val apk = System.getenv("SECURITY_CENTER_APK")?.let(::File)
        assumeTrue(apk?.isFile == true)
        val index = DexOperandIndex.fixture(apk!!.path)
        val targets = SecurityCenterDockResolver(index).resolve()
        val replace = index.code(targets.getValue("m.replaceSlot"))
        assertTrue(replace.calls.any { it.method.definingClass == "Ljava/util/List;" && it.method.name == "set" })
        val append = index.code(targets.getValue("m.appendSlot"))
        assertTrue(append.calls.any { it.method.name == "notifyItemInserted" })
        assertEquals(targets.getValue("m.replaceSlot").substringBefore("->"), targets.getValue("m.appendSlot").substringBefore("->"))
        assertTrue(targets.getValue("f.layoutEditing").endsWith(":Z"))
    }
}
