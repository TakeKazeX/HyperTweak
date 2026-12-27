package com.takekazex.hypertweak.hook.runtime.settings

import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups
import org.junit.Assert.*
import org.junit.Test

class RuntimeSettingsSnapshotTest {
    @Test fun forceGroupPublishersSurviveReloadAndClearOnReset() {
        val key = PlatformSettingsKeys.KEY_FORCE_GROUP_EXEMPT_APPS
        val publishers = setOf("example.first", "example.second")
        val ledger = RuntimeSettingsLedger()
        assertTrue(ledger.accept(RuntimeSettingsSnapshot.read(1, mapOf(key to publishers))!!))
        val restored = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
        assertEquals(publishers, restored.value(key))
        val reset = RuntimeSettingsSnapshot.read(2, emptyMap<String, Any>())!!
        assertEquals(setOf(RuntimeSettingsGroups.FORCE_GROUP_EXEMPTIONS), restored.changedGroups(reset))
        assertTrue(restored.accept(reset))
        assertTrue(restored.owns(key))
        assertNull(restored.value(key))
    }

    @Test fun completeSnapshotOwnsMissingKeysSoOldRemoteValuesCannotReturn() {
        val ledger = RuntimeSettingsLedger()
        assertTrue(ledger.accept(RuntimeSettingsSnapshot.read(1, mapOf("icon_duo_enabled" to true))!!))
        assertEquals(true, ledger.value("icon_duo_enabled"))
        assertTrue(ledger.accept(RuntimeSettingsSnapshot.read(2, emptyMap<String, Any>())!!))
        assertTrue(ledger.owns("icon_duo_enabled"))
        assertNull(ledger.value("icon_duo_enabled"))
        assertFalse(ledger.owns("unregistered_setting"))
    }
    @Test fun newerSnapshotsSurviveReloadWhileStaleAndConflictingRepliesAreRejected() {
        val current = RuntimeSettingsSnapshot.read(8, mapOf("icon_stacked_enabled" to true,
            "systemui_cc_network_first_row" to false))!!
        val old = RuntimeSettingsLedger().also { assertTrue(it.accept(current)) }
        val restored = RuntimeSettingsLedger().also { it.restore(old.save()) }
        assertFalse(restored.accept(RuntimeSettingsSnapshot.read(7, mapOf("icon_stacked_enabled" to false))!!))
        assertFalse(restored.accept(RuntimeSettingsSnapshot.read(8, mapOf("icon_stacked_enabled" to false))!!))
        assertEquals(true, restored.value("icon_stacked_enabled"))
        assertTrue(restored.accept(current.mutate("systemui_cc_network_first_row", true, 9)!!))
        assertEquals(true, restored.value("systemui_cc_network_first_row"))
    }

    @Test fun upgradeFromOldGroupsAddsNewRoutesAndPreservesThePersistedGuardProviderValue() {
        val oldGroups = setOf(RuntimeSettingsGroups.ICONS, RuntimeSettingsGroups.ISLANDS)
        val legacy = RuntimeSettingsSnapshot.read(1, mapOf("icon_duo_enabled" to true), oldGroups)!!
        val restored = RuntimeSettingsLedger().also {
            it.restore(arrayOf(1L, hashMapOf("icon_duo_enabled" to true), oldGroups.toList()))
        }
        assertEquals(true, restored.value("icon_duo_enabled"))
        val upgraded = RuntimeSettingsSnapshot.read(2, mapOf(
            "icon_duo_enabled" to true,
            PlatformSettingsKeys.KEY_GUARD_PROVIDER_DISABLE_ENVIRONMENT_CHECK to true,
            PlatformSettingsKeys.KEY_SECURITY_CENTER_SKIP_LOCAL_SU_CHECK to false,
            PlatformSettingsKeys.KEY_CONTACTS_BUSINESS_HALL_IGNORE_OFFLINE to false,
        ))!!
        assertEquals(setOf(RuntimeSettingsGroups.SECURITY_CHECKS, RuntimeSettingsGroups.OFFLINE_CONFIG),
            RuntimeSettingsGroups.changed(legacy.values, upgraded.values))
        assertTrue(restored.accept(upgraded))
        assertEquals(true, restored.value(PlatformSettingsKeys.KEY_GUARD_PROVIDER_DISABLE_ENVIRONMENT_CHECK))
        assertEquals(false, restored.value(PlatformSettingsKeys.KEY_SECURITY_CENTER_SKIP_LOCAL_SU_CHECK))
        val reset = RuntimeSettingsSnapshot.read(3, emptyMap<String, Any>())!!
        assertTrue(restored.accept(reset))
        assertTrue(restored.owns(PlatformSettingsKeys.KEY_SECURITY_CENTER_SKIP_LOCAL_SU_CHECK))
        assertNull(restored.value(PlatformSettingsKeys.KEY_SECURITY_CENTER_SKIP_LOCAL_SU_CHECK))
        assertNull(RuntimeSettingsSnapshot.read(4, mapOf(
            PlatformSettingsKeys.KEY_GUARD_PROVIDER_DISABLE_ENVIRONMENT_CHECK to "true"
        )))
    }

}
