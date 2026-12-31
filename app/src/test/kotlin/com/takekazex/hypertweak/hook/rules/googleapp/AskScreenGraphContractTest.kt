package com.takekazex.hypertweak.hook.rules.googleapp

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.hook.base.dex.MethodDescriptorCodec as Codec
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class AskScreenGraphContractTest {
    private fun Method.references(target: String, prefix: String): Boolean = implementation?.instructions?.any {
        if (!it.opcode.name.uppercase().startsWith(prefix)) false else when (val ref = (it as? ReferenceInstruction)?.reference) {
            is MethodReference -> Codec.descriptor(ref) == target
            is FieldReference -> Codec.descriptor(ref) == target
            else -> false
        }
    } == true

    private fun resolve(index: DexOperandIndex, root: String, entry: String): List<AskScreenGraphContract.Match> {
        return AskScreenGraphContract.resolve(index, root,
            callers = { target -> index.methods.filter { it.references(Codec.descriptor(target), "INVOKE") } },
            uses = { target ->
                val descriptor = Codec.descriptor(target)
                AskScreenGraphContract.FieldUses(
                    index.methods.filter { it.references(descriptor, "IGET") || it.references(descriptor, "SGET") },
                    index.methods.filter { it.references(descriptor, "IPUT") || it.references(descriptor, "SPUT") },
                )
            },
            isOmniEntry = { target ->
                if (Codec.descriptor(target) != entry) false else {
                    val code = index.code(target)
                    val field = code.reads.single()
                    assertEquals(field.type, code.calls.single().method.returnType)
                    assertTrue(index.classDefinition(field.definingClass)!!.staticFields.any {
                        Codec.descriptor(it) == Codec.descriptor(field) && it.accessFlags and 0x4000 != 0
                    })
                    true
                }
            },
        )
    }

    private fun artifact(variable: String, digest: String): File {
        val path = System.getenv(variable)
        assumeTrue("Set $variable to the verified APK", !path.isNullOrBlank())
        val file = File(path!!)
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val bytes = ByteArray(131072)
            while (true) { val count = input.read(bytes); if (count < 0) break; hash.update(bytes, 0, count) }
        }
        assertEquals(digest, hash.digest().joinToString("") { "%02x".format(it) })
        return file
    }

    @Test fun oldHostResolvesTheConnectedGraphWithoutUsingAnyHintLogText() {
        val apk = artifact("GOOGLE_APP_APK", "693c70e37b329840e93fe1b1683a251fea773f511adb4aa01b396193b8936ae2")
        val index = DexOperandIndex(listOf(apk))
        val result = resolve(index, "Ldwta;->bx(Lexcq;)Z", "Ldvmi;->f()Z").single()
        assertEquals("Leb;->h(Landroid/view/View;)Landroid/support/v4/app/Fragment;",
            AskScreenGraphContract.fragmentLookup(index, "Leb;", "Landroid/support/v4/app/Fragment;"))
        assertEquals("Ldtbp;->d()Z", result.eligibility)
        assertEquals("Ldxue;->w:Z", result.hint)
        assertEquals("Ldxue;->g:Ldtbp;", result.modelCoordinator)
        assertEquals(AskScreenGraphContract.ModelFields("Ldxue;->N:Z", null), modelFields(index, result))
    }

    @Test fun installedHostResolvesAfterRenamedDiagnosticAndExtractedRenderer() {
        val apk = artifact("GOOGLE_APP_CURRENT_APK", "c997af570b358f3f1e2b995f25bfd02c67e09cf2a3541bf17942c52cc84b0335")
        val index = DexOperandIndex(listOf(apk))
        val result = resolve(index, "Ldygl;->bG(Lezbq;)Z", "Ldwyp;->f()Z").single()
        assertEquals("Lec;->h(Landroid/view/View;)Landroid/support/v4/app/Fragment;",
            AskScreenGraphContract.fragmentLookup(index, "Lec;", "Landroid/support/v4/app/Fragment;"))
        assertEquals("Ldunh;->d()Z", result.eligibility)
        assertEquals("Ldzhs;->v:Z", result.hint)
        assertEquals("Ldunh;->d:Z", result.cached)
        assertEquals("Ldzhs;->g:Ldunh;", result.modelCoordinator)
        assertEquals("Ldunh;->f:Ldwyp;", result.entryOwner)
        val constructor = index.definition(result.constructor!!)!!
        val parameters = constructor.parameterTypes.map(CharSequence::toString)
        assertEquals(AskScreenGraphContract.ModelFields("Ldzhs;->O:Z", null), modelFields(index, result))
        assertTrue(parameters.flatMap { index.classDefinition(it)?.fields?.toList().orEmpty() }
            .any { it.definingClass == "Ldzhg;" && it.type == "Ldzhs;" })
    }

    @Test fun screenHintAndAttachmentAreKeptWhileTheBlankHintBranchIsDisabled() {
        val apk = artifact("GOOGLE_APP_1777_APK", "111a60b58ddef6273406d1583d95f83de94552170d02e81e010c30b68063beaa")
        val index = DexOperandIndex(listOf(apk))
        val result = resolve(index,
            "Lcom/google/android/libraries/lens/view/main/MainFragmentPeer;->cc(Lfcwt;)Z",
            "Leaoq;->f()Z",
        ).single()
        assertEquals("Ldybs;->e()Z", result.eligibility)
        assertEquals("Leczu;->v:Z", result.hint)
        assertEquals(AskScreenGraphContract.ModelFields("Leczu;->P:Z", "Leczu;->x:Z"), modelFields(index, result))
        assertEquals("Lec;->h(Landroid/view/View;)Landroid/support/v4/app/Fragment;",
            AskScreenGraphContract.fragmentLookup(index, "Lec;", "Landroid/support/v4/app/Fragment;"))
    }

    @Test fun removedAttachmentBranchStillResolvesHintAndSuppression() {
        val apk = artifact("GOOGLE_APP_1783_APK", "79ee3318a3305f63e2462c2a26cdb5c08a11dbf9e1830fffb005e177b29595da")
        val index = DexOperandIndex(listOf(apk))
        val result = resolve(index,
            "Lcom/google/android/libraries/lens/view/main/MainFragmentPeer;->cj(Lfufg;)Z",
            "Lerps;->f()Z",
        ).single()
        assertEquals("Lepcy;->e()Z", result.eligibility)
        assertEquals("Letyp;->u:Z", result.hint)
        assertEquals("Lepcy;->f:Z", result.cached)
        assertEquals("Letyp;->g:Lepcy;", result.modelCoordinator)
        assertEquals("Lepcy;->h:Lerps;", result.entryOwner)
        assertEquals(AskScreenGraphContract.ModelFields(null, "Letyp;->w:Z"), modelFields(index, result))
        assertEquals("Lec;->h(Landroid/view/View;)Landroid/support/v4/app/Fragment;",
            AskScreenGraphContract.fragmentLookup(index, "Lec;", "Landroid/support/v4/app/Fragment;"))
        val modelUnspecified = AskScreenGraphContract.enumConstantField(
            index,
            index.strings("MODEL_MODE_UNSPECIFIED"),
            "MODEL_MODE_UNSPECIFIED",
        )!!
        val modelRegular = AskScreenGraphContract.enumConstantField(
            index,
            index.strings("MODEL_MODE_GEMINI_REGULAR"),
            "MODEL_MODE_GEMINI_REGULAR",
        )!!
        assertEquals("Lhybr;->a:Lhybr;", Codec.descriptor(modelUnspecified))
        assertEquals("Lhybr;->b:Lhybr;", Codec.descriptor(modelRegular))
        val regularReaders = index.methods.filter { it.references(Codec.descriptor(modelRegular), "SGET") }
        assertEquals(
            AskScreenGraphContract.ModelIndicator(
                peerConstructor = "Lfylx;-><init>(Landroid/content/Context;Landroid/support/v4/app/Fragment;Lgxih;Lfywd;Ldtna;Lfert;Levlh;Lfumy;Levld;Lyfx;Liaef;Lferh;Lfyjp;Lyfx;Lfygl;Lekex;Liejj;Liejj;Lfzon;Lfvbb;Ldnvn;ZLhpxj;ZLdnvb;ZLgwrf;Lhpxj;ZLhpxj;ZZZLyfx;ZZZZLybd;Lgaed;Lybd;ZZZLyfx;ZZZLandroid/view/inputmethod/InputMethodManager;Lgwnl;Lfzti;Lyfx;Lyfx;ZZZZZLgvyh;Lyfx;Letow;Lfyap;ZZZZZZZZZZZZZZZLcom/google/android/libraries/search/searchbox/aim/AiModeInputViewModel;Lcom/google/android/libraries/search/searchbox/aim/AiModeImageUploadHelper;Lfymu;Lfywt;Lfzug;Lfyno;Lfyws;Lybd;Lgwqm;Lffqw;Lfyjq;Liebc;Liebc;)V",
                flag = "Lfylx;->B:Z",
                createView = "Lfylx;->d(Landroid/view/LayoutInflater;Landroid/view/ViewGroup;Landroid/os/Bundle;)Landroid/view/View;",
            ),
            AskScreenGraphContract.resolveModelIndicator(index, modelUnspecified, modelRegular, regularReaders),
        )
        assertEquals(
            AskScreenGraphContract.ModelPersistence(
                selectItemMethod = "Lfzmw;->i(Lfznt;Ljava/lang/String;)V",
                modelsSectionEnum = "Lfznt;->d:Lfznt;",
                defaultModelMethod = "Lfyjp;->a(Lhkwt;ZZZZ)Lhybr;",
                forNumberMethod = "Lhybr;->a(I)Lhybr;",
                configField = "Lhkwt;->c:Lhycg;",
                capabilitiesField = "Lhycg;->c:Lhycc;",
                supportedModelsField = "Lhycc;->d:Lhpkc;",
            ),
            AskScreenGraphContract.resolveModelPersistence(
                index,
                modelRegular,
                regularReaders,
                callers = { target -> index.methods.filter { it.references(Codec.descriptor(target), "INVOKE") } },
            ),
        )
    }

    @Test fun directHintGateResolvesAllAskScreenContractsOn1784() {
        val apk = artifact("GOOGLE_APP_1784_APK", "6d34486e6b457b97fce96cb23f3cb6fcde278b7c163591c9dca5db8cd3abe8fb")
        val index = DexOperandIndex(listOf(apk))
        val result = resolve(index,
            "Lcom/google/android/libraries/lens/view/main/MainFragmentPeer;->cl(Lfxep;)Z",
            "Leujb;->f()Z",
        ).single()
        assertEquals("Lerva;->e()Z", result.eligibility)
        assertEquals("Lerva;->e:Z", result.cached)
        assertEquals("Lerva;->h:Leujb;", result.entryOwner)
        assertFalse(result.hasHintModel)
        assertNull(result.constructor)
        assertNull(result.hint)
        assertNull(result.modelCoordinator)

        val modelUnspecified = AskScreenGraphContract.enumConstantField(
            index,
            index.strings("MODEL_MODE_UNSPECIFIED"),
            "MODEL_MODE_UNSPECIFIED",
        )!!
        val modelRegular = AskScreenGraphContract.enumConstantField(
            index,
            index.strings("MODEL_MODE_GEMINI_REGULAR"),
            "MODEL_MODE_GEMINI_REGULAR",
        )!!
        val regularReaders = index.methods.filter { it.references(Codec.descriptor(modelRegular), "SGET") }
        val modelIndicator = AskScreenGraphContract.resolveModelIndicator(
            index,
            modelUnspecified,
            modelRegular,
            regularReaders,
        )
        assertNotNull("modelIndicator must resolve on 17.84", modelIndicator)

        val modelPersistence = AskScreenGraphContract.resolveModelPersistence(
            index,
            modelRegular,
            regularReaders,
            callers = { target -> index.methods.filter { it.references(Codec.descriptor(target), "INVOKE") } },
        )
        assertNotNull("modelPersistence must resolve on 17.84", modelPersistence)
    }

    @Test fun staticDefaultModelMethodStillResolvesPersistenceOn1786() {
        val apk = artifact("GOOGLE_APP_1786_APK", "8ac167500f2b0d08365d1e56a49d3eb723ed40e825367fd45c1dea3428387bfc")
        val index = DexOperandIndex(listOf(apk))
        val modelRegular = AskScreenGraphContract.enumConstantField(
            index,
            index.strings("MODEL_MODE_GEMINI_REGULAR"),
            "MODEL_MODE_GEMINI_REGULAR",
        )!!
        assertEquals(
            AskScreenGraphContract.ModelPersistence(
                selectItemMethod = "Lggxq;->i(Lggyn;Ljava/lang/String;)V",
                modelsSectionEnum = "Lggyn;->d:Lggyn;",
                defaultModelMethod = "Lgfta;->b(Lhste;ZZZZ)Ligbi;",
                forNumberMethod = "Ligbi;->a(I)Ligbi;",
                configField = "Lhste;->c:Ligbx;",
                capabilitiesField = "Ligbx;->c:Ligbt;",
                supportedModelsField = "Ligbt;->d:Lhxhm;",
            ),
            AskScreenGraphContract.resolveModelPersistence(
                index,
                modelRegular,
                index.methods.filter { it.references(Codec.descriptor(modelRegular), "SGET") },
                callers = { target -> index.methods.filter { it.references(Codec.descriptor(target), "INVOKE") } },
            ),
        )
    }

    private fun modelFields(index: DexOperandIndex, graph: AskScreenGraphContract.Match) =
        AskScreenGraphContract.modelFields(index, graph, index.methods.filter { it.references(graph.hint!!, "IGET") })
}
