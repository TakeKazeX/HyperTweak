package com.takekazex.hypertweak.hook.base

import org.junit.Assert.*
import org.junit.Test
import java.util.Properties

class DexKitCacheIdentityTest {
    private fun identity(
        path: String = "/data/app/base.apk",
        modified: Long = 5,
        size: Long = 100,
        digest: String? = "verified",
    ) = DexKitCacheIdentity(path = path, modified = modified, size = size, fullDigest = digest)

    @Test fun `a changed apk metadata clears every entry in the file`() {
        val before = identity(modified = 5)
        val after = identity(modified = 6)
        val properties = Properties().apply {
            before.stamp(this)
            setProperty("feature_one", "OldOwner")
            setProperty("feature_two", "OtherOldOwner")
        }

        assertFalse(after.prepare(properties))
        assertTrue("a rejected identity must clear the whole file", properties.isEmpty())
    }

    @Test fun `replacing a split invalidates the cache even when base apk is unchanged`() {
        val base = "/data/app/base.apk"
        val withOldSplit = DexKitCacheIdentity(
            path = base, modified = 5, size = 100,
            splits = listOf(DexKitCacheIdentity.SplitStamp("/data/app/split_config.arm64.apk", 10, 1)),
        )
        val properties = Properties().apply { withOldSplit.stamp(this); setProperty("v.target", "La;->a()V") }
        val withNewSplit = DexKitCacheIdentity(
            path = base, modified = 5, size = 100,
            splits = listOf(DexKitCacheIdentity.SplitStamp("/data/app/split_config.arm64.apk", 20, 2)),
        )

        assertFalse("a split-only change must invalidate", withNewSplit.prepare(properties))
        assertTrue(properties.isEmpty())
    }

    @Test fun `a full digest mismatch rejects a cache entry`() {
        val stamped = identity(digest = "recorded")
        val properties = Properties().apply { stamped.stamp(this) }
        val audited = stamped.copy(fullDigest = "different")

        assertFalse("complete bytes must gate reads", audited.prepare(properties))
    }

}