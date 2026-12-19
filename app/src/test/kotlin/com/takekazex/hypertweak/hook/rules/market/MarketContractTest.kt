package com.takekazex.hypertweak.hook.rules.market

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.ui.page.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class MarketContractTest {
    @Test fun actualApkDefinesEveryBoundaryAndItsCallers() {
        val apk = System.getenv("MARKET_APK")?.let(::File)
        assumeTrue("Set MARKET_APK to validate installed host bytecode", apk?.isFile == true)
        val dex = DexOperandIndex.fixture(apk!!.path)
        val contract = MarketResolver(dex).resolve()
        println("MISSING=" + MarketTargets.all.filter { "target:${it.descriptor}" !in contract })
        println("NO_CALLERS=" + MarketTargets.all.filter { t -> contract.keys.none { it.startsWith("caller:${t.descriptor}:") } })
        println("INITIALIZERS=" + contract.values.filter { "-><clinit>" in it })
        fun called(target: MarketTarget) = contract.keys.any { it.startsWith("caller:${target.descriptor}:") }
        for (target in MarketTargets.all) assertEquals(target.descriptor, contract["target:${target.descriptor}"])
        assertNotNull(contract["homeTabs"])
        val presentation = setOf(MarketTargets.HOT_WORDS, MarketTargets.SECURITY_CARD,
            MarketTargets.FEED, MarketTargets.THEME, MarketTargets.WEB_PAGE)
        for (target in MarketTargets.all.filter { it.descriptor in presentation }) {
            assertTrue(target.descriptor, called(target))
        }
        // A store update may stop calling one redundant boundary (13.x no longer calls
        // needShowAdsWithSourceFile; isSourceFileShowAdStyle carries that path). Its hook stays
        // harmless, but every policy must still reach the host through an executing caller.
        for ((key, targets) in MarketTargets.all.groupBy { it.key }) {
            assertTrue("No executing caller for policy $key", targets.any(::called))
        }
        assertTrue("Cannot reflect class initializers", contract.values.none { "-><clinit>" in it })
        println("MARKET_CONTRACT targets=${MarketTargets.all.size} entries=${contract.size}")
    }

}
