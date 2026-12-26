package com.takekazex.hypertweak.hook.preferences

import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.settings.contract.LauncherDesktopKeys

import com.takekazex.hypertweak.hook.logging.AppLogStore
import com.takekazex.hypertweak.hook.nativebridge.NativeRuleMutation
import com.takekazex.hypertweak.hook.nativebridge.NativeRuleStateSnapshot
import com.takekazex.hypertweak.hook.nativebridge.NativeSnapshotLedger
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsSignal
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsSnapshot
import android.content.SharedPreferences
import androidx.core.content.edit
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.util.logging.SettingsDiagnostics
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import com.takekazex.hypertweak.util.storage.commitEdit

/** Owns serialized write transactions; reads and compatibility projections stay outside. */
internal class SettingsMutationWriter(private val storage: Storage) {
    interface Storage {
        val settingsMutationLock: Any
        val isInitialized: Boolean
        val remotePrefs: SharedPreferences
        val localSourcePrefs: SharedPreferences?
        val isLocalOnly: Boolean
        fun invalidate(key: String)
        val serializedWriter: ExecutorService
    }
    private val settingsMutationLock get() = storage.settingsMutationLock
    private val isInitialized get() = storage.isInitialized
    private val remotePrefs get() = storage.remotePrefs
    private val localSourcePrefs get() = storage.localSourcePrefs
    private val isLocalOnly get() = storage.isLocalOnly
    private val serializedWriter get() = storage.serializedWriter
    private fun appLocalStore() = localSourcePrefs
    private companion object {
        const val KEY_PREFS_EPOCH = "prefs_epoch"
        const val INITIAL_EPOCH = 0L
    }

    private val nativeMirrorLock = Any()

    data class Receipt(val values: Map<String, *>, val revision: Long, val localMirror: Boolean)

    /** Backup snapshots must fail on queue timeout instead of reporting stale data as current. */
    fun awaitPendingWrites() {
        if (isInitialized && !isLocalOnly && localSourcePrefs !== remotePrefs) {
            AcknowledgedSettingsTask.run(serializedWriter) { Unit }
        }
    }

    /** External edits share the UI writer, acknowledgement and rollback boundary. */
    fun inspect(): Receipt = synchronized(settingsMutationLock) {
        check(isInitialized && !isLocalOnly) { "BACKEND_UNAVAILABLE" }
        AcknowledgedSettingsTask.run(serializedWriter) {
            check(isInitialized && !isLocalOnly) { "BACKEND_UNAVAILABLE" }
            val backend = remotePrefs
            check(backend !== localSourcePrefs) { "BACKEND_UNAVAILABLE" }
            val snapshot = RuntimeSettingsSignal.lastAcknowledged() ?: error("BACKEND_UNAVAILABLE")
            Receipt(committedValues(snapshot, backend), snapshot.revision, true)
        }
    }

    private fun committedValues(snapshot: RuntimeSettingsSnapshot, backend: SharedPreferences): Map<String, *> =
        backend.all.filterKeys { !RuntimeSettingsSnapshot.owns(it) } + snapshot.values

    fun patch(changes: Map<String, Any>, remove: Set<String>, expectedRevision: Long?,
        authorize: () -> Unit): Receipt = synchronized(settingsMutationLock) {
        check(isInitialized && !isLocalOnly) { "BACKEND_UNAVAILABLE" }
        AcknowledgedSettingsTask.run(serializedWriter) {
            authorize()
            check(isInitialized && !isLocalOnly) { "BACKEND_UNAVAILABLE" }
            val backend = remotePrefs
            check(backend !== localSourcePrefs) { "BACKEND_UNAVAILABLE" }
            val before = RuntimeSettingsSignal.lastAcknowledged() ?: error("BACKEND_UNAVAILABLE")
            check(expectedRevision == null || expectedRevision == before.revision) { "REVISION_CONFLICT" }
            val old = committedValues(before, backend)
            val next = (old - remove + changes).toMutableMap()
            val nativeKeys = NativeRuleStateSnapshot(false, 3, false).settingsValues().keys -
                setOf("prefs_epoch", PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION)
            if ((changes.keys + remove).any { it in nativeKeys }) {
                next[PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION] = maxOf(
                    (old[PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION] as? Long ?: 0) + 1,
                    android.os.SystemClock.elapsedRealtimeNanos())
            }
            requireNotNull(NativeRuleStateSnapshot.read { next }) { "INVALID_NATIVE_SETTINGS" }
            val runtime = RuntimeSettingsSignal.prepareReplacement(next)
            authorize()
            check(!isLocalOnly && backend === remotePrefs) { "BACKEND_CHANGED" }
            try {
                check(backend.commitEdit {
                    remove.forEach { this.remove(it) }
                    changes.forEach { (key, value) -> putPreferenceValue(key, value) }
                    next[PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION]?.let {
                        putPreferenceValue(PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION, it)
                    }
                    RuntimeSettingsSignal.write(this, runtime)
                }) { "COMMIT_REJECTED" }
            } catch (error: Exception) {
                // RemotePreferences may expose a rejected editor's shadow values.
                runCatching {
                    check(backend.commitEdit {
                        clear()
                        old.forEach { (key, value) -> if (value != null) putPreferenceValue(key, value) }
                        RuntimeSettingsSignal.write(this, before, complete = true)
                    }) { "ROLLBACK_REJECTED" }
                }.onFailure { SettingsDiagnostics.e("DebugSettings", "rollback failed", it) }
                throw error
            }
            RuntimeSettingsSignal.acknowledge(runtime)
            val mirrored = runCatching {
                localSourcePrefs?.takeIf { it !== remotePrefs }?.let { local ->
                    check(local.commitEdit {
                        remove.forEach { this.remove(it) }
                        changes.forEach { (key, value) -> putPreferenceValue(key, value) }
                        next[PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION]?.let {
                            putPreferenceValue(PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION, it)
                        }
                    }) { "LOCAL_MIRROR_REJECTED" }
                }
                true
            }.onFailure { SettingsDiagnostics.e("DebugSettings", "local mirror failed after remote commit", it) }.getOrDefault(false)
            (changes.keys + remove).forEach(storage::invalidate)
            Receipt(next, runtime.revision, mirrored)
        }
    }

    fun write(localKey: String? = null, nativeMutation: Pair<String, Any>? = null, runtimeMutation: Pair<String, Any>? = null, runtimeChanges: Map<String, Any> = emptyMap(), block: SharedPreferences.Editor.() -> Unit) {
        synchronized(settingsMutationLock) {
            if (localKey != null && AppLogStore.isRuntimeKey(localKey)) {
                val local = appLocalStore() ?: return
                runCatching { check(local.commitEdit(block)) { "Local runtime-state commit rejected" } }
                    .onFailure { SettingsDiagnostics.e("Preferences", "local runtime-state write failed", it) }
                return
            }
            val nativeChange = nativeMutation != null
            if (!isInitialized) return
            val local = localSourcePrefs
            val revision = if (nativeChange) runCatching {
                NativeSnapshotLedger.nextRevision(maxOf(remotePrefs.getLong(PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION, 0),
                    local?.getLong(PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION, 0) ?: 0), android.os.SystemClock.elapsedRealtimeNanos())
            }.onFailure { SettingsDiagnostics.e("NativeRules", "native settings commit identity invalid", it) }.getOrNull() ?: return else 0
            runCatching { synchronized(nativeMirrorLock) {
                local?.edit { block(); if (nativeChange) putLong(PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION, revision) }
            } }
                .onFailure { SettingsDiagnostics.e("Preferences", "local settings write failed", it) }
            if (isLocalOnly || local === remotePrefs) return
            serializedWriter.execute {
                // Synchronous commit: libxposed's RemotePreferences Editor.apply() is asynchronous on
                // its own executor, so a process killed right after a setting change (e.g. the in-page
                // "Restart SystemUI" action or the generic restart dialog) could die before the daemon
                // write lands — and Preferences.flush() only drains this queue, not libxposed's. A
                // blocking commit makes flush() honest: once this queue is drained, every setting that
                // was written is already visible to the hooked processes that read the daemon copy.
                runCatching {
                    val snapshot = nativeMutation?.let { mutation ->
                        val baseline = RuntimeSettingsSignal.lastAcknowledged()?.values?.let { values -> NativeRuleStateSnapshot.read { values } }
                            ?: error("native settings baseline unavailable")
                        NativeRuleMutation.apply(baseline, mutation.first, mutation.second, revision)
                    }
                    val changes = runtimeMutation?.let { mapOf(it) }.orEmpty() + runtimeChanges + snapshot?.settingsValues().orEmpty()
                    val runtime = if (changes.isNotEmpty()) RuntimeSettingsSignal.prepare(changes)
                        else RuntimeSettingsSignal.lastAcknowledged()
                    // The native subset travels inside the acknowledged snapshot above
                    // (NativeRuleStateSnapshot.settingsValues is merged into `changes`), so the
                    // delta plan already repairs a rejected editor's shadow values. Rewriting the
                    // subset here as well only inflated every callback by the full native payload.
                    val committed = remotePrefs.commitEdit {
                        block()
                        if (runtime != null) RuntimeSettingsSignal.write(this, runtime)
                    }
                    if (committed && changes.isNotEmpty() && runtime != null) RuntimeSettingsSignal.acknowledge(runtime)
                    if (!committed) {
                        SettingsDiagnostics.w("Preferences", "remote pref commit rejected by daemon (settings not synced)")
                    } else if (snapshot != null) {
                        // Do not overwrite newer app-local edits already queued behind this one.
                        synchronized(nativeMirrorLock) {
                            if (local != null && NativeRuleMutation.canMirror(snapshot,
                                    local.getLong(KEY_PREFS_EPOCH, INITIAL_EPOCH),
                                    local.getLong(PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION, 0))) {
                                local.edit {
                                    putBoolean(PlatformSettingsKeys.KEY_HIDE_RECENTS_CLEAR_BUTTON, snapshot.hidden)
                                    putInt(PlatformSettingsKeys.KEY_OPENED_FOLDER_COLUMNS, snapshot.columns)
                                    putBoolean(PlatformSettingsKeys.KEY_CONTEXTUAL_SEARCH_LONG_PRESS, snapshot.contextualSearch)
                                    putBoolean(PlatformSettingsKeys.KEY_ALLOW_ANDROID_WIDGETS_TO_ASSISTANT, snapshot.assistantWidgets)
                                    putBoolean(PlatformSettingsKeys.KEY_RECENTS_CARD_HAPTIC, snapshot.recentsHaptic)
                                    putBoolean(PlatformSettingsKeys.KEY_FOLDER_STACK_PREVIEW, snapshot.folderStack)
                                    putBoolean(PlatformSettingsKeys.KEY_ANDROID_WIDGET_STACK, snapshot.widgetStack)
                                    putBoolean(PlatformSettingsKeys.KEY_XIAOAI_GESTURE_OPTIONS, snapshot.xiaoaiOptions)
                                    putBoolean(PlatformSettingsKeys.KEY_NATIVE_PAD_DOCK, snapshot.nativePadDock)
                                    putBoolean(PlatformSettingsKeys.KEY_LAUNCHER_SMALL_WINDOW_MENU, snapshot.smallWindowMenu)
                                    putBoolean(PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU, snapshot.shareAppMenu)
                                    putBoolean(PlatformSettingsKeys.KEY_LAUNCHER_SHORTCUT_MANAGEMENT, snapshot.shortcutManagement)
                                    putString(PlatformSettingsKeys.KEY_LAUNCHER_TITLES, snapshot.titles)
                                    putBoolean(PlatformSettingsKeys.KEY_LAUNCHER_WORKSPACE_LOOP, snapshot.workspaceLoop)
                                    putBoolean(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_CENTER, snapshot.recentsHeaderCenter)
                                    putBoolean(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_ICON, snapshot.recentsHeaderHideIcon)
                                    putBoolean(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_TITLE, snapshot.recentsHeaderHideTitle)
                                    putBoolean(PlatformSettingsKeys.KEY_LAUNCHER_BADGE_ICON_COLOR, snapshot.badgeColor)
                                    putBoolean(PlatformSettingsKeys.KEY_LAUNCHER_CLOCK_WIDGET, snapshot.clockWidget)
                                    putBoolean(PlatformSettingsKeys.KEY_LAUNCHER_FOLDER_LAUNCH_CLOSE, snapshot.folderLaunchClose)
                                    putInt(PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS, snapshot.dockGlass)
                                    putInt(PlatformSettingsKeys.KEY_LAUNCHER_LAYOUT_MARGINS, snapshot.layoutMargins)
                                    putInt(PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS, snapshot.bottomCorners)
                                    putInt(LauncherDesktopKeys.KEY_ICON_THEME_MODE, snapshot.iconThemeMode)
                                    putInt(LauncherDesktopKeys.KEY_ICON_THEME_COLOR, snapshot.iconThemeColor)
                                    putInt(LauncherDesktopKeys.KEY_GRID, snapshot.desktopGrid)
                                    putInt(LauncherDesktopKeys.KEY_ICON_SIZE_PERCENT, snapshot.iconPercent)
                                    putLong(PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION, snapshot.revision)
                                    putLong(KEY_PREFS_EPOCH, snapshot.epoch)
                                }
                            }
                        }
                    }
                }.onFailure { t ->
                    SettingsDiagnostics.w("Preferences", "remote pref write failed; retrying on next write", t)
                }
            }
        }
    }

    /** Applies one remote mutation after all previously queued writes and waits for its result.
     * Blocking commit on the writer is required before an acknowledged snapshot is published. */
    fun commitRemoteMutation(nativeSnapshot: NativeRuleStateSnapshot,
        replacement: Map<String, *>, block: SharedPreferences.Editor.() -> Unit): Boolean {
        if (!isInitialized) return false
        fun commit(): Boolean {
            val previous = HashMap(remotePrefs.all.filterKeys { isLocalOnly || !AppLogStore.isRuntimeKey(it) })
            val previousRuntime = if (isLocalOnly) null else RuntimeSettingsSignal.lastAcknowledged()
            fun rollback() = runCatching {
                check(remotePrefs.commitEdit {
                    clear()
                    previous.forEach { (key, value) -> if (value != null) putPreferenceValue(key, value) }
                    previousRuntime?.let { RuntimeSettingsSignal.write(this, it, complete = true) }
                }) { "settings mutation rollback rejected" }
            }.onFailure { SettingsDiagnostics.w("Preferences", "settings mutation rollback failed", it) }
            return try {
                val runtime = if (isLocalOnly) null else RuntimeSettingsSignal.prepareReplacement(replacement + nativeSnapshot.settingsValues())
                remotePrefs.commitEdit {
                    block()
                    if (!isLocalOnly) remotePrefs.all.keys.filter(AppLogStore::isRuntimeKey).forEach { remove(it) }
                    runtime?.let { RuntimeSettingsSignal.write(this, it, complete = true) }
                }.also { committed ->
                    if (!committed) { SettingsDiagnostics.w("Preferences", "settings mutation commit rejected"); rollback() }
                    else if (runtime != null) RuntimeSettingsSignal.acknowledge(runtime)
                }
            } catch (error: Exception) {
                SettingsDiagnostics.e("Preferences", "settings mutation failed", error)
                rollback()
                false
            }
        }
        if (isLocalOnly || localSourcePrefs === remotePrefs) return commit()
        return runCatching { AcknowledgedSettingsTask.run(serializedWriter) { commit() } }
            .onFailure { SettingsDiagnostics.e("Preferences", "waiting for settings mutation failed", it) }.getOrDefault(false)
    }

    /**
     * Writes a string and waits for the remote preferences commit to finish. This is used for
     * state that is immediately followed by restarting a hooked process, where an asynchronous
     * daemon write can otherwise race process startup.
     */
    fun putStringSynchronous(key: String, value: String) {
        storage.invalidate(key)
        if (AppLogStore.isRuntimeKey(key)) {
            write(localKey = key) { putString(key, value) }
            return
        }
        if (!isInitialized) return
        val local = localSourcePrefs
        runCatching { local?.edit(commit = true) { putString(key, value) } }.onFailure { DebugLog.w("SettingsWriter", "local source write failed", it) }
        if (isLocalOnly || local === remotePrefs) return
        val task = serializedWriter.submit {
            runCatching {
                val runtime = if (RuntimeSettingsSnapshot.owns(key)) RuntimeSettingsSignal.prepare(key, value)
                    else RuntimeSettingsSignal.lastAcknowledged()
                val committed = remotePrefs.commitEdit {
                    putString(key, value)
                    if (runtime != null) RuntimeSettingsSignal.write(this, runtime)
                }
                if (committed && runtime != null && RuntimeSettingsSnapshot.owns(key)) RuntimeSettingsSignal.acknowledge(runtime)
            }.onFailure { t ->
                SettingsDiagnostics.w("Preferences", "synchronous remote pref write failed", t)
            }
        }
        runCatching { task.get(3, TimeUnit.SECONDS) }.onFailure { DebugLog.w("SettingsWriter", "remote write did not finish", it) }
    }

}
