package com.takekazex.hypertweak.hook.base.dex

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.hook.rules.camera.preferenceGates
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.immutable.*
import com.android.tools.smali.dexlib2.immutable.instruction.*
import com.android.tools.smali.dexlib2.immutable.reference.*
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DexOperandIndexTest {
    @get:Rule val temporary = TemporaryFolder()
    private val key = "pref_feature_key"
    private fun gate(name: String) = ImmutableMethodReference("Lfixture/Gates;", name, emptyList(), "Z")
    private fun invoke(name: String) = ImmutableInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0, gate(name))
    private fun key() = ImmutableInstruction21c(Opcode.CONST_STRING, 2, ImmutableStringReference(key))
    private fun method(name: String, instructions: List<Instruction>) = ImmutableMethod(
        "Lfixture/Screen;", name, emptyList(), "V", 9, emptySet(), emptySet(),
        ImmutableMethodImplementation(4, instructions, emptyList(), emptyList()),
    )
    private fun index(vararg methods: ImmutableMethod): DexOperandIndex {
        val file = temporary.newFile("${System.nanoTime()}.dex")
        val type = ImmutableClassDef("Lfixture/Screen;", 1, "Ljava/lang/Object;", emptyList(),
            null, emptySet(), emptyList(), methods.toList())
        DexPool.writeTo(file.absolutePath, ImmutableDexFile(Opcodes.getDefault(), listOf(type)))
        return DexOperandIndex.fixture(file.absolutePath)
    }
    private fun guarded(name: String, gate: String) = method(name, listOf(
        invoke(gate), ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
        ImmutableInstruction21t(Opcode.IF_EQZ, 0, 4), key(), ImmutableInstruction10x(Opcode.RETURN_VOID),
    ))

    @Test fun `callers match the exact descriptor, not just the member name`() {
        fun call(owner: String, params: List<String>) = ImmutableInstruction35c(Opcode.INVOKE_STATIC, params.size, 0, 0, 0, 0, 0,
            ImmutableMethodReference(owner, "target", params, "Z"))
        val ret = ImmutableInstruction10x(Opcode.RETURN_VOID)
        val dex = index(
            method("exact", listOf(call("Lfixture/Gates;", emptyList()), ret)),
            method("otherOwner", listOf(call("Lfixture/Other;", emptyList()), ret)),
            method("otherSignature", listOf(call("Lfixture/Gates;", listOf("I")), ret)),
            method("exactAgain", listOf(call("Lfixture/Gates;", listOf("I")), call("Lfixture/Gates;", emptyList()), ret)),
        )
        val target = "Lfixture/Gates;->target()Z"
        assertEquals(setOf("exact", "exactAgain"), dex.callers(listOf(target)).map { it.name }.toSet())
        assertEquals(setOf("exact", "otherSignature", "exactAgain"),
            dex.callers(listOf(target, "Lfixture/Gates;->target(I)Z")).map { it.name }.toSet())
        assertTrue(dex.callers(emptyList()).isEmpty())
        assertTrue(dex.callers(listOf("Lfixture/Gates;->absent()Z")).isEmpty())
    }

    @Test fun `same key with different guarded capabilities remains ambiguous`() {
        val dex = index(guarded("one", "firstCapability"), guarded("two", "secondCapability"))
        assertEquals(2, dex.preferenceGates(key).size)
    }

    @Test fun `a branch must dominate the key and cannot be bypassed by another edge`() {
        val dex = index(method("page", listOf(
            invoke("bypass"), ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
            ImmutableInstruction21t(Opcode.IF_EQZ, 0, 8), // 4 -> key at 12
            invoke("notRequired"), ImmutableInstruction11x(Opcode.MOVE_RESULT, 1),
            ImmutableInstruction21t(Opcode.IF_EQZ, 1, 4), // 10 -> return at 14
            key(), ImmutableInstruction10x(Opcode.RETURN_VOID),
        )))
        assertTrue(dex.preferenceGates(key).isEmpty())
    }

    @Test fun `APK index includes root multidex and ignores embedded asset DEX`() {
        index(guarded("page", "capability"))
        val primary = temporary.root.listFiles()!!.single { it.extension == "dex" }.readBytes()
        val secondary = temporary.newFile("secondary.dex")
        val method = ImmutableMethod("Lfixture/Secondary;", "second", emptyList(), "V", 9,
            emptySet(), emptySet(), guarded("unused", "other").implementation)
        DexPool.writeTo(secondary.path, ImmutableDexFile(Opcodes.getDefault(), listOf(
            ImmutableClassDef("Lfixture/Secondary;", 1, "Ljava/lang/Object;", emptyList(), null,
                emptySet(), emptyList(), listOf(method)),
        )))
        val apk = temporary.newFile("fixture.apk")
        java.util.zip.ZipOutputStream(apk.outputStream()).use { zip ->
            mapOf("classes.dex" to primary, "classes2.dex" to secondary.readBytes(),
                "assets/embedded.dex" to primary, "res/raw/image.bin" to byteArrayOf(0, 1)).forEach { (name, bytes) ->
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        val methods = DexOperandIndex.fixture(apk.path).strings(key)
        assertEquals(2, methods.size)
        assertEquals(setOf("page", "second"), methods.map { it.name }.toSet())
    }

}
