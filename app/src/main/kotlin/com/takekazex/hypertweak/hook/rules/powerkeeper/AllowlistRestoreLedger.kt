package com.takekazex.hypertweak.hook.rules.powerkeeper

/**
 * Packages PowerKeeper removed from the user allowlist while they were on it. Each record allows
 * exactly one later add of that package; every add PowerKeeper makes consumes the record, so a
 * native restore while blocking is off leaves nothing behind.
 */
internal class AllowlistRestoreLedger {
    private val restorable = HashSet<String>()

    @Synchronized fun recordRemoval(pkg: String) { restorable += pkg }

    /** A null policy means blocking is off or the provider was unavailable. */
    @Synchronized fun filterAdds(requested: List<String>, unrestricted: Set<String>?, fcmLive: Boolean): List<String> =
        requested.filter { pkg ->
            restorable.remove(pkg) || unrestricted == null || pkg in unrestricted ||
                (fcmLive && pkg == "com.google.android.gms")
        }

    @Synchronized fun snapshot(): HashSet<String> = HashSet(restorable)

    @Synchronized fun restore(saved: Collection<*>) { saved.forEach { if (it is String) restorable += it } }
}
