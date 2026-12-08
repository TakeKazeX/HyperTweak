package com.takekazex.hypertweak.hook.preferences

import com.takekazex.hypertweak.hook.MutationTestPreferences
import com.takekazex.hypertweak.hook.logging.AppLogStore
import com.takekazex.hypertweak.hook.nativebridge.NativeRuleStateSnapshot
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsSignal
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsSnapshot
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class SettingsMutationWriterTest {
    private class Storage(val local: MutationTestPreferences = MutationTestPreferences(), val remote: MutationTestPreferences = MutationTestPreferences(), override var isLocalOnly: Boolean = false) : SettingsMutationWriter.Storage {
        override val settingsMutationLock = Any()
        override var isInitialized = true
        override val remotePrefs = remote.prefs
        override val localSourcePrefs = local.prefs
        override val serializedWriter = Executors.newFixedThreadPool(1)
        val invalidated = mutableListOf<String>()
        override fun invalidate(key: String) { invalidated += key }
        fun drain() { serializedWriter.submit {}.get(5, TimeUnit.SECONDS) }
    }
    private fun isolated(localOnly: Boolean = false, block: (Storage, SettingsMutationWriter) -> Unit) {
        val storage = Storage(isLocalOnly = localOnly)
        val fields = listOf("source", "acknowledged").map { RuntimeSettingsSignal::class.java.getDeclaredField(it).apply { isAccessible = true } }
        val saved = fields.map { it.get(RuntimeSettingsSignal) }
        try {
            fields[0].set(RuntimeSettingsSignal, storage.remote.prefs)
            fields[1].set(RuntimeSettingsSignal, RuntimeSettingsSnapshot.read(10L, emptyMap<String, Any>())!!)
            block(storage, SettingsMutationWriter(storage))
            storage.drain()
        } finally {
            storage.serializedWriter.shutdown()
            check(storage.serializedWriter.awaitTermination(5, TimeUnit.SECONDS))
            fields.zip(saved).forEach { (field, value) -> field.set(RuntimeSettingsSignal, value) }
        }
    }
    @Test fun ordinaryWritesAreQueuedAndAcknowledgedInOrder() = isolated { s, writer ->
        val key = SystemUiSettingsKeys.KEY_SLIDER_SHOW_PERCENTAGE
        writer.write(runtimeMutation = key to true) { putBoolean(key, true) }
        writer.write(runtimeMutation = key to false) { putBoolean(key, false) }
        s.drain()
        assertEquals(false, s.local.persisted[key])
        assertEquals(false, s.remote.persisted[key])
        assertEquals(false, RuntimeSettingsSignal.lastAcknowledged()!!.values[key])
        assertEquals(12L, RuntimeSettingsSignal.lastAcknowledged()!!.revision)
    }

    @Test fun backupBarrierWaitsForEarlierRemoteWrites() = isolated { s, writer ->
        writer.write { putString("backup_value", "latest") }
        writer.awaitPendingWrites()
        assertEquals("latest", s.remote.persisted["backup_value"])
    }

    @Test fun acceptedReplacementAdvancesEpochAndClearsOldValues() = isolated { s, writer ->
        s.remote.values["obsolete"] = true
        for (epoch in 1L..2L) {
            val snapshot = NativeRuleStateSnapshot(false, 3, false, revision = epoch, epoch = epoch)
            assertTrue(writer.commitRemoteMutation(snapshot, emptyMap<String, Any>()) { clear(); putLong("prefs_epoch", epoch) })
            assertEquals(epoch, s.remote.persisted["prefs_epoch"])
            assertEquals(epoch, RuntimeSettingsSignal.lastAcknowledged()!!.values["prefs_epoch"])
        }
        assertFalse(s.remote.values.containsKey("obsolete"))
    }

    @Test fun resetAndRestoreAdvanceEpochOnlyAfterTheRealWriterAcknowledges() = isolated { s, writer ->
        val cache = MutationTestPreferences()
        val backups = SettingsBackupManager(object : SettingsBackupManager.Storage {
            override val logLock = Any()
            override val settingsMutationLock = s.settingsMutationLock
            override val isInitialized get() = s.isInitialized
            override val remotePrefs = s.remotePrefs
            override val localSourcePrefs = s.localSourcePrefs
            override fun cache() = cache.prefs
            override fun invalidate() = Unit
            override fun flush() = s.drain()
            override fun isRuntimeKey(key: String) = key == "prefs_epoch" || AppLogStore.isRuntimeKey(key)
            override fun commit(snapshot: NativeRuleStateSnapshot, replacement: Map<String, *>, edit: android.content.SharedPreferences.Editor.() -> Unit) = writer.commitRemoteMutation(snapshot, replacement, edit)
        })
        assertTrue(backups.clearAllSettings())
        assertEquals(1L, s.remote.persisted["prefs_epoch"])
        assertEquals(1L, s.local.persisted["prefs_epoch"])
        assertEquals(1L, cache.persisted["prefs_epoch"])
        val key = SystemUiSettingsKeys.KEY_SLIDER_SHOW_PERCENTAGE
        val backup = SettingsBackupCodec.encode(mapOf(key to true))
        s.remote.shadowBeforeAcknowledgement = true
        s.remote.rejectNext = true
        assertThrows(IllegalStateException::class.java) { backups.restoreSettings(backup) }
        assertEquals(1L, s.remote.persisted["prefs_epoch"])
        assertEquals(1L, s.local.persisted["prefs_epoch"])
        assertEquals(1L, cache.persisted["prefs_epoch"])
        assertEquals(1, backups.restoreSettings(backup))
        assertEquals(2L, s.remote.persisted["prefs_epoch"])
        assertEquals(2L, s.local.persisted["prefs_epoch"])
        assertEquals(2L, cache.persisted["prefs_epoch"])
        assertEquals(true, s.remote.persisted[key])
        assertEquals(true, cache.persisted[key])
    }

}
