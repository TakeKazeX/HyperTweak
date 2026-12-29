package com.takekazex.hypertweak.ui.search

import android.content.Context
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.edit
import com.takekazex.hypertweak.ui.page.saveKey

/**
 * The search results the user opened most recently and the latest queries, newest first.
 * Rows are stored under a key made of the route, tab and string resource names, so history survives
 * app updates and locale changes; a row whose key no longer exists in the index is dropped from view.
 */
internal class SearchHistory(
    private val context: Context,
    private val items: List<SearchItem>,
    private val keyOf: (SearchEntry) -> String,
) {
    private val prefs = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val byKey = items.associateBy { keyOf(it.entry) }
    private var keys by mutableStateOf(load(KEY_ENTRIES))

    var queries by mutableStateOf(load(KEY_QUERIES))
        private set

    val recent: List<SearchItem> get() = keys.mapNotNull(byKey::get)

    /** Remembers [entry] as opened, and the [query] that found it unless it came from the history. */
    fun record(entry: SearchEntry, query: String) {
        keys = push(keys, keyOf(entry), LIMIT)
        prefs.edit { putString(KEY_ENTRIES, keys.joinToString("\n")) }
        recordQuery(query)
    }

    /** Remembers the [query] of a search that ended without opening a result, if it matched any. */
    fun recordSearch(query: String) {
        if (SettingsSearch.search(items, query).isNotEmpty()) recordQuery(query)
    }

    private fun recordQuery(query: String) {
        // Pasted text can hold line breaks, which separate the stored queries.
        val text = query.replace('\n', ' ').trim()
        if (text.isEmpty()) return
        queries = push(queries, text, QUERY_LIMIT)
        prefs.edit { putString(KEY_QUERIES, queries.joinToString("\n")) }
    }

    fun clear() {
        keys = emptyList()
        queries = emptyList()
        prefs.edit {
            remove(KEY_ENTRIES)
            remove(KEY_QUERIES)
        }
    }

    private fun load(name: String): List<String> =
        prefs.getString(name, null).orEmpty().split('\n').filter { it.isNotEmpty() }

    companion object {
        const val PREFERENCES_NAME = "settings_search_history"
        private const val KEY_ENTRIES = "entries"
        private const val KEY_QUERIES = "queries"
        const val LIMIT = 10
        const val QUERY_LIMIT = 5

        /** [key] moved to the front, without duplicates, capped at [limit]. */
        fun push(keys: List<String>, key: String, limit: Int): List<String> =
            (listOf(key) + keys.filter { it != key }).take(limit)

        fun entryKey(resources: Resources, entry: SearchEntry): String {
            fun name(id: Int) = if (id == 0) "" else resources.getResourceEntryName(id)
            return "${entry.route.saveKey}|${entry.tab}|${name(entry.title)}|${name(entry.section)}"
        }
    }
}

@Composable
internal fun rememberSearchHistory(items: List<SearchItem>): SearchHistory {
    val context = LocalContext.current
    val resources = LocalResources.current
    return remember(items) { SearchHistory(context, items) { SearchHistory.entryKey(resources, it) } }
}
