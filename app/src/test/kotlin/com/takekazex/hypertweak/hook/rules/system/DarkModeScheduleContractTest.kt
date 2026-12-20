package com.takekazex.hypertweak.hook.rules.system

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class DarkModeScheduleContractTest {
    private fun source(): File {
        val file = System.getenv("SERVICES_JAR")?.let(::File)
        assumeTrue("Set SERVICES_JAR for actual framework contract checks", file?.isFile == true)
        return file!!
    }
    @Test fun currentServicesResolvesBothAutomaticRoutesAndNativePublication() {
        val contract = DarkModeScheduleResolver(DexOperandIndex.fixture(source().path)).resolve()
        assertTrue(contract.getValue("predicate").endsWith("()Z"))
        assertTrue(contract.getValue("wait").endsWith(":Z"))
        assertTrue(contract.getValue("update").endsWith("(II)V"))
        assertTrue(contract.getValue("callers").lines().size >= 6)
        println("DARK_MODE_CONTRACT=$contract")
    }
}
