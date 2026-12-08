package com.takekazex.hypertweak.hook.base.dex

import com.takekazex.hypertweak.hook.base.DexKitCacheIdentity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DexCacheStoreTest {
    private lateinit var cacheDir: File

    private object Feature : DexFeature {
        override val id = "test.feature"
        override val schema = 1
    }

    @Before
    fun setUp() {
        cacheDir = Files.createTempDirectory("hypertweak-dex-cache").toFile()
    }

    @After
    fun tearDown() {
        cacheDir.deleteRecursively()
    }

    private fun apk(bytes: String = "apk"): File =
        File(cacheDir, "target-" + System.nanoTime() + ".apk").apply {
            writeText(bytes)
            setLastModified(1_700_000_000_000L)
        }

    private fun identityOf(apk: File): DexKitCacheIdentity =
        DexKitCacheIdentity.withFullDigest(requireNotNull(DexKitCacheIdentity.capture(apk)))

    @Test
    fun `round trips values for the same build identity`() {
        val apk = apk()
        val identity = identityOf(apk)
        DexCacheStore(Feature, cacheDir).write(apk, mapOf("first" to "La;->a()V", "second" to ""), identity)

        val loaded = DexCacheStore(Feature, cacheDir).read(apk, identity)

        assertEquals(mapOf("first" to "La;->a()V", "second" to ""), loaded)
    }

    @Test
    fun `rejects an APK with a different size`() {
        val apk = apk()
        DexCacheStore(Feature, cacheDir).write(apk, mapOf("k" to "v"), identityOf(apk))
        apk.appendText("changed")

        assertNull(DexCacheStore(Feature, cacheDir).read(apk, identityOf(apk)))
    }

    @Test
    fun `rejects a corrupt cache file`() {
        val apk = apk()
        val file = File(cacheDir, "hypertweak_dex_test.feature.properties")
        file.writeText("not a properties file\u0000")

        assertNull(DexCacheStore(Feature, cacheDir).read(apk, identityOf(apk)))
    }

}
