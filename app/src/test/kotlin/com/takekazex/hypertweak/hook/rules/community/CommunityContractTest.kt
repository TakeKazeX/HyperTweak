package com.takekazex.hypertweak.hook.rules.community

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class CommunityContractTest {
    private fun source(): File {
        val file = System.getenv("COMMUNITY_APK")?.let(::File)
        assumeTrue("Set COMMUNITY_APK to check actual host bytecode", file?.isFile == true)
        return file!!
    }
    @Test fun actualFeedbackGraphResolvesUniquelyDespiteCrashSdkModelGetter() {
        val dex = DexOperandIndex.fixture(source().path)
        assertEquals(2, dex.strings("ro.product.model").size)
        val contract = CommunityResolver(dex).resolve()
        assertTrue(contract.getValue("build").contains("ExtraB;->buildData"))
        assertTrue(contract.getValue("model").endsWith("->model:Ljava/lang/String;"))
        assertTrue(contract.getValue("app").contains("PackInfo;->appName:"))
        println("COMMUNITY_CONTRACT=$contract")
    }
    class Pack(@JvmField var name: String?)
    class Client(@JvmField var model: String = "native")
    class Payload(@JvmField var apps: ArrayList<Any?>? = null, @JvmField var client: Client? = Client()) {
        fun build() = Unit
    }
    private fun access() = CommunityAccess(Payload::class.java.getDeclaredMethod("build"), emptyList(),
        Payload::class.java.getDeclaredField("apps"), Payload::class.java.getDeclaredField("client"),
        Client::class.java.getDeclaredField("model"), Pack::class.java.getDeclaredField("name"))
    @Test fun filteringRemovesWholeModuleEntriesPreservesOthersAndDoesNotMutateSharedList() {
        val shared = arrayListOf<Any?>(Pack("com.takekazex.hypertweak"), Pack("other"), null,
            Pack("com.sevtinge.hyperceiler"), Pack(null))
        val payload = Payload(shared)
        access().apply(payload, true, "custom")
        assertEquals(5, shared.size)
        assertEquals(3, payload.apps!!.size)
        assertEquals("other", (payload.apps!![0] as Pack).name)
        assertEquals("custom", payload.client!!.model)
        access().apply(payload, true, "custom")
        assertEquals(3, payload.apps!!.size)
    }
}
