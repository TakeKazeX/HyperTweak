package com.takekazex.hypertweak.hook.rules.securitycenter

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterGameBoosterResolver
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class SecurityCenterGameBoosterContractTest {
    private fun apk(): File {
        val file = System.getenv("SECURITY_CENTER_APK")?.let(::File)
        assumeTrue("Set SECURITY_CENTER_APK for target verification", file?.isFile == true)
        return file!!
    }
    @Test fun resolvesActualGatesAndKeepsNoUsingPredicateOutOfHooks() {
        val resolver = SecurityCenterGameBoosterResolver(DexOperandIndex.fixture(apk().path))
        val gun = resolver.gunsight()
        val macro = resolver.macro()
        assertEquals("Lb9/a;->l(Ljava/lang/String;)Z", gun["m.gunsight"])
        assertEquals("Lda/b;->h(Landroid/content/Context;Ljava/lang/String;Z)Z", macro["m.macro"])
        assertEquals("Lda/b;->f(Z)Z", macro["m.setting"])
        assertEquals(setOf("m.macro", "m.setting"), macro.keys.filter { it.startsWith("m.") }.toSet())
        assertEquals("Lda/b;->d(Landroid/content/Context;Ljava/lang/String;)Z", macro["e.noUsing"])
        assertTrue(macro.getValue("callers").contains(macro.getValue("e.start")))
        assertEquals("Lu9/b;->e()Z", macro["model.invalid"])
        assertEquals(gun["model.invalid"], macro["model.invalid"])
        assertEquals(3, macro.getValue("model.contexts").lines().size)
        assertTrue(macro.getValue("model.contexts").contains(macro.getValue("e.start")))
        println("GAMEBOOSTER_CONTRACT gunsight=$gun macro=$macro")
    }
}
