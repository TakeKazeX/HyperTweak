package com.takekazex.hypertweak.hook.runtime.settings

import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups

internal object RuntimeSettingsStore {
    private val ledger = RuntimeSettingsLedger()
    private var target: String? = null
    fun configure(process: String, systemServer: Boolean) { target = RuntimeSettingsGroups.target(process, systemServer) }

    /** A selection change can add this process to the IME group after it has started. */
    fun registerImeTargets(snapshot: RuntimeSettingsSnapshot) {
        val packages = snapshot.values[com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys.KEY_AOSP_IME_PACKAGES]
            as? Set<*> ?: return
        RuntimeSettingsGroups.registerImeTargets(packages.filterIsInstance<String>().toSet())
    }
    fun latest(): RuntimeSettingsSnapshot? = ledger.latest()
    fun values(): Map<String, Any>? = ledger.latest()?.values

    fun changedGroups(next: RuntimeSettingsSnapshot): Set<String> = ledger.changedGroups(next)
    fun changedKeys(next: RuntimeSettingsSnapshot): Set<String> = ledger.changedKeys(next)
    fun owns(key: String): Boolean = ledger.owns(key) && (target?.let { RuntimeSettingsGroups.owns(it, key) } ?: true)
    fun value(key: String): Any? = ledger.value(key)
    fun accept(next: RuntimeSettingsSnapshot): Boolean = ledger.accept(next).also {
        if (it) {
            RuntimeSettingsReadCache.memo.clear()
            HookSettingsSnapshots.refresh()
        }
    }
    /**
     * Adopts the committed daemon copy as this process's baseline, so a cold host start does not
     * have to wake (or spawn) the module process for a snapshot it can already read.
     *
     * Every acknowledged commit writes [RuntimeSettingsGroups.REVISION] in the same editor as the
     * owned values, and a rejected editor never reaches the daemon, so the daemon copy at revision
     * R is exactly the snapshot the module would send. The baseline is built the way
     * [RuntimeSettingsProtocol.encode]/[RuntimeSettingsProtocol.decode] build it, so a later
     * module snapshot with equal values diffs to no groups instead of a full reapply.
     *
     * Returns true when the ledger now holds a baseline at least as new as the daemon revision.
     */
    fun seed(remote: Map<String, *>): Boolean {
        val target = target ?: return false
        val revision = remote[RuntimeSettingsGroups.REVISION] as? Long ?: return false
        if (revision <= 0) return false
        // A restored ledger at this revision that lacks a group this build added must still get
        // the module's reply (the new group's full application); only a complete one is current.
        if ((ledger.latest()?.revision ?: 0) >= revision) return current(revision)
        @Suppress("UNCHECKED_CAST")
        val present = remote.filterValues { it != null } as Map<String, Any>
        val baseline = baselineFor(target, revision, present) ?: return false
        accept(baseline)
        return current(revision)
    }

    /** The ledger is at least [committed] and owns every group this build assigns to the target. */
    fun current(committed: Long): Boolean {
        val target = target ?: return false
        val latest = ledger.latest() ?: return false
        return committed > 0 && latest.revision >= committed &&
            latest.groups.containsAll(RuntimeSettingsGroups.forTarget(target))
    }

    /** The snapshot the module would deliver to [target] for the committed [values]. */
    fun baselineFor(target: String, revision: Long, values: Map<String, Any>): RuntimeSettingsSnapshot? {
        val groups = RuntimeSettingsGroups.forTarget(target).takeIf { it.isNotEmpty() } ?: return null
        return RuntimeSettingsSnapshot.read(revision, RuntimeSettingsGroups.subset(target, values), groups)
    }

    fun save(): Array<Any>? = ledger.save()
    fun restore(saved: Any?) {
        ledger.restore(saved)
        RuntimeSettingsReadCache.memo.clear()
        HookSettingsSnapshots.refresh()
    }
}
