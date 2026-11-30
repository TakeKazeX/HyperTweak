package com.takekazex.hypertweak.settings.contract

/**
 * Stored form of the share-menu and Open-with editors. Each list is newline-separated flattened
 * `ComponentName`s (`package/class`). Hidden lists are unordered; pinned lists keep the user's order.
 * UI and hooks share this codec so both read the same wire format.
 */
object ShareMenuLists {
    /** Splits a stored list, dropping blank and malformed entries and duplicates, keeping order. */
    fun decode(raw: String): List<String> =
        raw.lineSequence().map { it.trim() }.filter(::isComponent).distinct().toList()

    fun encode(entries: Iterable<String>): String = entries.filter(::isComponent).distinct().joinToString("\n")

    /** A flattened component has a non-blank package and class separated by a single '/'. */
    fun isComponent(value: String): Boolean {
        val slash = value.indexOf('/')
        return slash > 0 && slash < value.lastIndex && value.indexOf('/', slash + 1) < 0 && value.none(Char::isWhitespace)
    }

    /**
     * Moves pinned entries to the front in pin order and keeps the native order for the rest.
     * [keysOf] maps an entry to every component it stands for (a merged tile can stand for several);
     * the entry ranks by its earliest pinned component. Returns null when the order would not change.
     */
    fun <T> pinnedOrder(items: List<T>, pinned: List<String>, keysOf: (T) -> List<String>): List<T>? {
        if (pinned.isEmpty() || items.size < 2) return null
        val rank = HashMap<String, Int>(pinned.size * 2).apply { pinned.forEachIndexed { i, key -> putIfAbsent(key, i) } }
        val ranked = items.mapIndexed { index, item ->
            Triple(item, keysOf(item).mapNotNull(rank::get).minOrNull() ?: Int.MAX_VALUE, index)
        }
        if (ranked.none { it.second != Int.MAX_VALUE }) return null
        val sorted = ranked.sortedWith(compareBy({ it.second }, { it.third })).map { it.first }
        return sorted.takeIf { result -> result.indices.any { result[it] !== items[it] } }
    }
}
