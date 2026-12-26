package com.takekazex.hypertweak.hook.rules.joyose

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.settings.contract.GameEnhanceCutoffs
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class GameEnhanceTest {
    @Test fun `stored cutoffs round-trip and drop invalid entries`() {
        val cutoffs = mapOf("com.b" to 48, "com.a" to GameEnhanceCutoffs.NEVER)
        assertEquals("com.a:0;com.b:48", GameEnhanceCutoffs.format(cutoffs))
        assertEquals(cutoffs, GameEnhanceCutoffs.parse("com.a:0;com.b:48;com.c:70;com.d;:45"))
        assertEquals(emptyMap<String, Int>(), GameEnhanceCutoffs.parse(""))
    }

    @Test fun `double-rate helpers raise only 120 Hz MEMC enhancement inputs`() {
        assertEquals(61f, GameEnhanceCutoffs.raiseDfps(40.6f, GameEnhanceCutoffs.REASON_ENHANCE_DFPS))
        assertEquals(40.6f, GameEnhanceCutoffs.raiseDfps(40.6f, 8))
        assertEquals(90f, GameEnhanceCutoffs.raiseDfps(90f, GameEnhanceCutoffs.REASON_ENHANCE_DFPS))
        val cmd = "\"Category:0,InputFPS:40,TargetFPS:120,MEMC:1,MEMCMode:0x2702,LDSR:1\""
        assertEquals(
            "\"Category:0,InputFPS:60,TargetFPS:120,MEMC:1,MEMCMode:0x2702,LDSR:1\"",
            GameEnhanceCutoffs.raiseCommandInputFps(cmd),
        )
        assertEquals(
            "\"Category:0,InputFPS:40,TargetFPS:120,MEMC:0,LDSR:1\"",
            GameEnhanceCutoffs.raiseCommandInputFps("\"Category:0,InputFPS:40,TargetFPS:120,MEMC:0,LDSR:1\""),
        )
        assertEquals(
            "\"Category:0,InputFPS:40,TargetFPS:60,MEMC:1,LDSR:1\"",
            GameEnhanceCutoffs.raiseCommandInputFps("\"Category:0,InputFPS:40,TargetFPS:60,MEMC:1,LDSR:1\""),
        )
    }

    @Test fun `Joyose resolves the performance-mode thresholds and their checks`() {
        val apk = System.getenv("JOYOSE_APK")
        assumeTrue("JOYOSE_APK is not set", !apk.isNullOrBlank() && File(apk).isFile)
        val contract = requireNotNull(GameEnhanceContract.resolve(DexOperandIndex.fixture(requireNotNull(apk))))
        assertEquals("Lt/a;->o()[F", DexOperandIndex.descriptor(contract.close))
        assertEquals("Lt/a;->n()[F", DexOperandIndex.descriptor(contract.recover))
        assertEquals(
            setOf(
                "Lcom/xiaomi/joyose/enhance/novatek/NovaTekEnhanceContext\$e;->handleMessage(Landroid/os/Message;)V",
                "Ll/b\$b;->handleMessage(Landroid/os/Message;)V",
            ),
            contract.checks.map(DexOperandIndex::descriptor).toSet(),
        )
        val doubleRate = requireNotNull(contract.doubleRate)
        assertEquals(
            "Lcom/xiaomi/joyose/utils/w;->h(Landroid/content/Context;Ljava/lang/String;FI)V",
            DexOperandIndex.descriptor(doubleRate.dfpsWriter),
        )
        assertEquals(
            "Lcom/xiaomi/joyose/enhance/novatek/a;->z(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;I)V",
            DexOperandIndex.descriptor(doubleRate.commandSender),
        )
    }
}
