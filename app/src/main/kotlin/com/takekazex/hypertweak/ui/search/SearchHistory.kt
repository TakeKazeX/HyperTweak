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
 * The search results the user opened most recently, newest first. Rows are stored under a key made
 * of the route, tab and string resource names, so history survives app updates and locale changes;
 * a row whose key no longer exists in the index is dropped from view.
 */
internal class SearchHistory(
    private val context: Context,
    private val items: List<SearchItem>,
    private val keyOf: (SearchEntry) -> String,
) {
    private val prefs = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val byKey = items.associateBy { keyOf(it.entry) }
    private var keys by mutableStateOf(prefs.getString(KEY_ENTRIES, null).orEmpty().split('\n').filter { it.isNotEmpty() })

    val recent: List<SearchItem> get() = keys.mapNotNull(byKey::get)

    fun record(entry: SearchEntry) = store(push(keys, keyOf(entry)))

    fun clear() = store(emptyList())

    private fun store(next: List<String>) {
        keys = next
        prefs.edit { if (next.isEmpty()) remove(KEY_ENTRIES) else putString(KEY_ENTRIES, next.joinToString("\n")) }
    }

    companion object {
        const val PREFERENCES_NAME = "settings_search_history"
        private const val KEY_ENTRIES = "entries"
        const val LIMIT = 10

        /** [key] moved to the front, without duplicates, capped at [LIMIT]. */
        fun push(keys: List<String>, key: String): List<String> =
            (listOf(key) + keys.filter { it != key }).take(LIMIT)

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
