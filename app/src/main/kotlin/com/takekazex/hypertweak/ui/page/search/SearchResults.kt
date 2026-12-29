package com.takekazex.hypertweak.ui.page.search

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.page.Route
import com.takekazex.hypertweak.ui.search.SearchEntry
import com.takekazex.hypertweak.ui.search.SearchGroup
import com.takekazex.hypertweak.ui.search.SearchHistory
import com.takekazex.hypertweak.ui.search.SearchItem
import com.takekazex.hypertweak.ui.search.SettingsSearchIndex
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The search index resolved once per locale; it holds a few hundred string ids. */
@Composable
internal fun rememberSearchItems(): List<SearchItem> {
    val resources = LocalResources.current
    val context = LocalContext.current
    return remember(resources) { resolveSearchItems(context) }
}

internal fun resolveSearchItems(context: android.content.Context, extra: List<SearchEntry> = emptyList()): List<SearchItem> {
    fun text(id: Int) = if (id == 0) "" else context.getString(id)
    val flip = com.takekazex.hypertweak.util.device.FlipDevice.isFlip(context)
    return (SettingsSearchIndex + extra).filter { flip || it.route != Route.Flip }.map {
        SearchItem(it, text(it.title), text(it.summary), text(it.page), text(it.section))
    }
}

/**
 * Matching rows grouped by the page that holds them. Each row's summary is the section it sits in
 * (or its own summary when the section only repeats the page). A blank query shows the recent
 * queries, which [onQuery] puts back into the input, and the recently opened results, with a row
 * that clears both. Shared by the classic search page and the OS4 glass search overlay.
 */
internal fun LazyListScope.searchResults(
    query: String,
    groups: List<SearchGroup>,
    history: SearchHistory,
    onQuery: (String) -> Unit,
    onOpen: (SearchEntry) -> Unit,
) {
    val open = { entry: SearchEntry ->
        history.record(entry, query)
        onOpen(entry)
    }
    if (query.isBlank()) {
        item(key = "queries") {
            val queries = history.queries
            if (queries.isNotEmpty()) {
                AppSection(
                    modifier = Modifier.padding(bottom = 12.dp),
                    title = stringResource(R.string.search_history),
                ) {
                    queries.forEach { recent ->
                        BasicComponent(title = recent, onClick = { onQuery(recent) })
                    }
                }
            }
        }
        item(key = "history") {
            val recent = history.recent
            if (recent.isNotEmpty()) {
                AppSection(
                    modifier = Modifier.padding(bottom = 12.dp),
                    title = stringResource(R.string.search_history_opened),
                ) {
                    recent.forEach { item ->
                        ArrowPreference(
                            title = item.title,
                            summary = item.page.takeIf { it.isNotEmpty() && it != item.title },
                            onClick = { open(item.entry) },
                        )
                    }
                }
            }
        }
        item(key = "clear") {
            if (history.queries.isNotEmpty() || history.recent.isNotEmpty()) {
                AppSection(modifier = Modifier.padding(bottom = 12.dp)) {
                    BasicComponent(
                        title = stringResource(R.string.search_history_clear),
                        titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.primary),
                        onClick = history::clear,
                    )
                }
            }
        }
        return
    }
    if (groups.isEmpty()) {
        item(key = "empty") {
            Text(
                text = stringResource(R.string.search_no_results),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                textAlign = TextAlign.Center,
            )
        }
    }
    items(groups, key = { group -> group.items.first().entry.let { "${it.route}/${it.tab}" } }) { group ->
        AppSection(
            modifier = Modifier.padding(bottom = 12.dp),
            title = group.label.ifEmpty { null },
        ) {
            group.items.forEach { item ->
                ArrowPreference(
                    title = item.title,
                    summary = item.detail(),
                    onClick = { open(item.entry) },
                )
            }
        }
    }
}

/** Where the row sits on its page, falling back to what it does. */
private fun SearchItem.detail(): String? =
    section.takeIf { it.isNotEmpty() && it != page && it != title }
        ?: summary.ifEmpty { null }
