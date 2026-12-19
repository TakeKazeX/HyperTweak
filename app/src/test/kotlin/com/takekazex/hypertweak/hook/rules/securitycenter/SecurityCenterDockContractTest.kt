package com.takekazex.hypertweak.hook.rules.securitycenter

import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterDockHost
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterDockResolver
import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.DexFile
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.rewriter.*
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory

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
    private fun fixture(duplicate: Boolean = false, missing: Boolean = false, missingEditor: Boolean = false, check: (Map<String, String>) -> Unit) {
        val apk = System.getenv("SECURITY_CENTER_APK")?.let(::File)
        assumeTrue("Set SECURITY_CENTER_APK for mutation checks", apk?.isFile == true)
        val contract = SecurityCenterDockResolver(DexOperandIndex.fixture(apk!!.path)).resolve()
        val members = contract.filterKeys { it.startsWith("m.") || it.startsWith("f.") }.values + contract.getValue("callers").lines()
        val owners = (members.map { it.substringBefore("->") } + contract.getValue("model") + contract.getValue("divider") + contract.getValue("placeholder") + contract.getValue("editorOwners").lines()).distinct()
        val types = owners.mapIndexed { index, type -> type to "Lfixture/dock/Owner$index;" }.toMap()
        val names = members.distinct().mapIndexed { index, ref -> ref to "member$index" }.toMap()
        fun type(value: String) = types[value] ?: value
        val rewriter = DexRewriter(object : RewriterModule() {
            override fun getTypeRewriter(rewriters: Rewriters) = Rewriter<String>(::type)
            override fun getMethodReferenceRewriter(rewriters: Rewriters) = Rewriter<MethodReference> { ref ->
                ImmutableMethodReference(type(ref.definingClass), names[DexOperandIndex.descriptor(ref)] ?: ref.name,
                    ref.parameterTypes.map { type(it.toString()) }, type(ref.returnType))
            }
            override fun getFieldReferenceRewriter(rewriters: Rewriters) = Rewriter<FieldReference> { ref ->
                ImmutableFieldReference(type(ref.definingClass), names["${ref.definingClass}->${ref.name}:${ref.type}"] ?: ref.name, type(ref.type))
            }
        })
        val folder = createTempDirectory("security-dock-contract-").toFile()
        try {
            val fixture = File(folder, "fixture.apk")
            val source = DexFileFactory.loadDexContainer(apk, Opcodes.getDefault())
            ZipOutputStream(fixture.outputStream()).use { output ->
                source.dexEntryNames.forEach { name ->
                    val original = source.getEntry(name)!!.dexFile
                    // Keep the entire connected owner graph; unrelated APK classes add no mutation coverage.
                    val graph = object : DexFile {
                        override fun getOpcodes() = original.opcodes
                        override fun getClasses() = original.classes.filter { it.type in owners }.toSet()
                    }
                    val selected = rewriter.dexFileRewriter.rewrite(graph).classes.filter {
                        (!missing || it.type != type(contract.getValue("m.fill").substringBefore("->"))) &&
                            (!missingEditor || it.type != type(contract.getValue("f.pinnable").substringBefore("->")))
                    }.toMutableSet()
                    val dex = object : DexFile {
                        override fun getOpcodes() = original.opcodes
                        override fun getClasses() = selected
                    }
                    val store = MemoryDataStore()
                    DexPool.writeTo(store, dex)
                    output.putNextEntry(ZipEntry(name.substringAfterLast('/')))
                    output.write(store.buffer, 0, store.size)
                    output.closeEntry()
                    store.close()
                }
                if (duplicate) {
                    val selected = source.dexEntryNames.flatMap { source.getEntry(it)!!.dexFile.classes }.filter { it.type in owners }.toSet()
                    val dex = object : DexFile {
                        override fun getOpcodes() = Opcodes.getDefault()
                        override fun getClasses() = selected
                    }
                    val store = MemoryDataStore()
                    DexPool.writeTo(store, dex)
                    output.putNextEntry(ZipEntry("classes999.dex"))
                    output.write(store.buffer, 0, store.size)
                    output.closeEntry()
                    store.close()
                }
            }
            if (duplicate || missing || missingEditor) {
                assertThrows(RuntimeException::class.java) { SecurityCenterDockResolver(DexOperandIndex.fixture(fixture.path)).resolve() }
            } else check(SecurityCenterDockResolver(DexOperandIndex.fixture(fixture.path)).resolve())
        } finally { folder.deleteRecursively() }
    }

}
