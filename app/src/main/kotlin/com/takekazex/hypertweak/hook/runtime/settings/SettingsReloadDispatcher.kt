package com.takekazex.hypertweak.hook.runtime.settings

/** Main-thread confined. A participant that returns false is retried a few times. */
internal class SettingsReloadDispatcher(
    private val post: (Runnable, Long) -> Unit,
    private val remove: (Runnable) -> Unit,
    private val failure: (String, Throwable?) -> Unit,
    /** Installs switch-gated features turned on, before participants re-apply living hosts. */
    private val beforeParticipants: () -> Unit = {},
    /** Removes switch-gated features turned off, after participants restored living hosts. */
    private val afterParticipants: () -> Unit = {},
) {
    private class Entry(val apply: (Set<String>) -> Boolean) { var retries = 0 }
    private val entries = linkedMapOf<String, Entry>()
    // null is a full-domain refresh; keyed changes must never narrow a pending full refresh.
    private val pending = linkedMapOf<String, Set<String>?>()
    /** Waiters for the end of the current work, and the groups that failed while they waited. */
    private val settled = arrayListOf<(Set<String>) -> Unit>()
    private val failed = linkedSetOf<String>()
    private var active = true
    private val task = Runnable { drain() }

    fun register(id: String, apply: (Set<String>) -> Boolean) {
        check(id !in entries) { "duplicate settings reload participant: $id" }
        entries[id] = Entry(apply)
    }

    fun request(ids: Set<String>) = request(ids, emptySet())

    /** [keys] are the committed keys whose values changed; they are passed to the participants. */
    fun request(ids: Set<String>, keys: Set<String>) = request(ids, keys, null)

    /** [onSettled] gets the failed ids once nothing is pending, immediately when nothing is to run. */
    fun request(ids: Set<String>, keys: Set<String>, onSettled: ((Set<String>) -> Unit)?) {
        if (!active) return
        onSettled?.let(settled::add)
        ids.filter(entries::containsKey).forEach { id ->
            pending[id] = if (keys.isEmpty() || id in pending && pending[id] == null) null
                else pending[id].orEmpty() + keys
            entries.getValue(id).retries = 0
        }
        if (pending.isNotEmpty()) { remove(task); post(task, 150L) } else settle()
    }
    private fun drain() {
        if (!active) return
        val work = pending.toList()
        pending.clear()
        if (work.isEmpty()) return
        runCatching(beforeParticipants).onFailure { fail("feature-enable", it) }
        work.forEach { (id, keys) ->
            val entry = entries.getValue(id)
            try {
                if (!entry.apply(keys.orEmpty())) {
                    if (entry.retries++ < RETRY_LIMIT) {
                        pending[id] = if (keys == null || id in pending && pending[id] == null) null
                            else pending[id].orEmpty() + keys
                    } else fail(id, null)
                }
            } catch (error: Throwable) { fail(id, error) }
        }
        runCatching(afterParticipants).onFailure { fail("feature-disable", it) }
        if (pending.isNotEmpty()) post(task, 250L) else settle()
    }
    private fun fail(id: String, error: Throwable?) { failed += id; failure(id, error) }
    private fun settle() {
        val result = failed.toSet()
        val waiters = settled.toList()
        failed.clear(); settled.clear()
        waiters.forEach { it(result) }
    }
    fun cancel() { active = false; remove(task); pending.clear(); settled.clear(); failed.clear() }
    fun resume() { active = true; request(entries.keys) }

    private companion object { const val RETRY_LIMIT = 4 }
}
