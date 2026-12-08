package com.takekazex.hypertweak.hook.runtime.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A host that seeds its baseline from the daemon copy must hold exactly what the module's
 * snapshot reply would carry, otherwise the next module reply turns into a full reapply.
 */
class RuntimeSettingsBaselineTest {
    private val committed: Map<String, Any> = mapOf(
        "icon_duo_enabled" to true,
        "icon_stacked_enabled" to false,
        "icon_tuner_position_val" to setOf("0:wifi", "1:mobile"),
        "unregistered_setting" to true,
    )

    /** What [RuntimeSettingsProtocol.encode] then [RuntimeSettingsProtocol.decode] deliver to [target]. */
    private fun moduleReply(target: String, revision: Long): RuntimeSettingsSnapshot {
        val acknowledged = RuntimeSettingsSnapshot.read(revision, committed)!!
        return RuntimeSettingsSnapshot.read(revision, RuntimeSettingsGroups.subset(target, acknowledged.values),
            RuntimeSettingsGroups.forTarget(target))!!
    }

    @Test fun localBaselineEqualsModuleReplyForEveryTarget() {
        for (target in listOf("com.android.systemui", "android", "com.miui.securitycenter", "com.android.camera")) {
            if (RuntimeSettingsGroups.forTarget(target).isEmpty()) continue
            val local = RuntimeSettingsStore.baselineFor(target, 42, committed)
            assertNotNull(target, local)
            assertEquals(target, moduleReply(target, 42), local)
        }
    }

    @Test fun laterModuleReplyWithSameValuesChangesNothing() {
        val target = "com.android.systemui"
        val ledger = RuntimeSettingsLedger()
        assertTrue(ledger.accept(RuntimeSettingsStore.baselineFor(target, 42, committed)!!))
        // The module's own baseline revision is max(elapsedRealtimeNanos, stored), so it may be newer.
        val reply = moduleReply(target, 99)
        assertEquals(emptySet<String>(), ledger.changedGroups(reply))
        assertEquals(emptySet<String>(), ledger.changedKeys(reply))
    }

    @Test fun restoredLedgerMissingANewGroupIsNotCurrent() {
        val target = "com.android.systemui"
        val all = RuntimeSettingsGroups.forTarget(target)
        assertTrue(all.size > 1)
        // An older generation saved one group fewer, at the daemon's current revision.
        val older = RuntimeSettingsSnapshot.read(42, RuntimeSettingsGroups.subset(target, committed), all - all.last())!!
        val ledger = RuntimeSettingsStore::class.java.getDeclaredField("ledger").apply { isAccessible = true }.get(RuntimeSettingsStore)
        val snapshotField = RuntimeSettingsLedger::class.java.getDeclaredField("snapshot").apply { isAccessible = true }
        val targetField = RuntimeSettingsStore::class.java.getDeclaredField("target").apply { isAccessible = true }
        val previousSnapshot = snapshotField.get(ledger)
        val previousTarget = targetField.get(RuntimeSettingsStore)
        try {
            snapshotField.set(ledger, null)
            RuntimeSettingsStore.configure(target, false)
            RuntimeSettingsStore.restore(arrayOf<Any>(older.revision, HashMap(older.values), ArrayList(older.groups)))
            assertFalse(RuntimeSettingsStore.current(42))
            assertFalse(RuntimeSettingsStore.seed(committed + (RuntimeSettingsGroups.REVISION to 42L)))
            RuntimeSettingsStore.restore(arrayOf<Any>(99L, HashMap(older.values), ArrayList(all)))
            assertTrue(RuntimeSettingsStore.current(42))
            assertTrue(RuntimeSettingsStore.seed(committed + (RuntimeSettingsGroups.REVISION to 42L)))
        } finally {
            snapshotField.set(ledger, previousSnapshot)
            targetField.set(RuntimeSettingsStore, previousTarget)
            RuntimeSettingsReadCache.memo.clear()
        }
    }

    @Test fun targetWithoutGroupsHasNoBaseline() {
        assertNull(RuntimeSettingsStore.baselineFor("com.example.unscoped", 42, committed))
    }
}
