package com.takekazex.hypertweak.hook.runtime.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Module side of the host receipts. Snapshots ask for a receipt only while [collect] runs, so
 * ordinary UI writes cause no host-to-module traffic. A receipt says the participants ran in that
 * process without reporting a failure; it cannot say what the user sees.
 */
internal object RuntimeSettingsReceipts {
    class Receipt(val revision: Long, val process: String, val failed: Set<String>)

    private val turn = Mutex()
    private val received = MutableStateFlow<List<Receipt>>(emptyList())
    @Volatile var wanted = false
        private set

    fun deliver(receipt: Receipt) {
        if (wanted) received.update { it + receipt }
    }

    /**
     * Runs [commit], then waits up to [timeoutMs] for a receipt from each of [processes] at the
     * committed revision or a later one. Returns what arrived by then, keyed by process.
     */
    suspend fun <T> collect(timeoutMs: Long, commit: suspend () -> T, revision: (T) -> Long,
        processes: (T) -> Set<String>): Pair<T, Map<String, Receipt>> = turn.withLock {
        received.value = emptyList()
        wanted = true
        try {
            val result = commit()
            val expected = processes(result)
            val floor = revision(result)
            fun arrived() = received.value.filter { it.revision >= floor }.associateBy { it.process }
            withTimeoutOrNull(timeoutMs) { received.first { arrived().keys.containsAll(expected) } }
            result to arrived()
        } finally { wanted = false }
    }
}
