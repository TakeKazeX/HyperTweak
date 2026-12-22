package com.takekazex.hypertweak.app.functions

import android.content.Context
import android.content.res.Configuration
import androidx.appfunctions.AppFunctionInvalidArgumentException
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.IconSettingsPreferencePolicy
import com.takekazex.hypertweak.settings.contract.IconSlotPolicy
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.settings.contract.debug.DebugSettingsCatalog
import com.takekazex.hypertweak.ui.page.Route
import com.takekazex.hypertweak.ui.page.search.resolveSearchItems
import com.takekazex.hypertweak.ui.page.systemui.controlcenter.CardRow
import com.takekazex.hypertweak.ui.page.systemui.icon.IconSlotCatalog
import com.takekazex.hypertweak.ui.search.SearchEntry
import com.takekazex.hypertweak.ui.search.SearchHistory
import com.takekazex.hypertweak.ui.search.SearchItem
import com.takekazex.hypertweak.ui.search.SettingsSearchIndex
import java.util.Locale

private val slotEntries = IconSlotCatalog.slots.associate { slot ->
    val tab = if (slot == IconSlotPolicy.SLOT_AIRPLANE || slot == IconSlotPolicy.SLOT_ROTATION_LOCK) 3 else 0
    val entry = SearchEntry(Route.IconTuner, tab, R.string.icon_page_title,
        R.string.icon_slots_title, IconSlotCatalog.bySlot.getValue(slot).labelRes, 0)
    entry to IconSettingsPreferencePolicy.slotKey(slot)
}

private val cards = CardRow.entries.associateBy {
    SearchEntry(Route.ControlCenterResize, -1, R.string.cc_resize_title,
        R.string.cc_size_section_cards, it.titleRes, R.string.cc_size_card_summary)
}

internal val extraEntries = functionExtras + slotEntries.keys + cards.keys

internal val functionSettings = (SettingsSearchIndex + extraEntries).mapNotNull { entry ->
    val bit = functionBits[entry.title]
    val key = if (entry in cards) SystemUiSettingsKeys.KEY_CC_CARD_SIZES else
        slotEntries[entry] ?: bit?.first ?: functionKeys[entry.title] ?: return@mapNotNull null
    val descriptor = DebugSettingsCatalog.entries.getValue(key)
    val format = descriptor.functionValues(bit?.second, functionLabels[entry.title]) ?: return@mapNotNull null
    entry to SettingSpec(descriptor, bit?.second, format, cards[entry]?.spec)
}.toMap()

private val specsById = functionSettings.values.associateBy { it.id }

/** Unmet [requirements] of this setting under [values]. */
internal fun SettingSpec.unmet(values: Map<String, *>): List<Requirement> = requirements(key).filter { needed ->
    val parent = specsById[needed.parent]
    val current = if (parent != null) parent.encode(values)
        else (values[needed.parent] ?: DebugSettingsCatalog.entries.getValue(needed.parent).default).toString()
    current !in needed.values
}

private val tabTitles = mapOf(
    Route.IconTuner to listOf(R.string.icon_tuner_tab_layout, R.string.icon_tuner_tab_mobile,
        R.string.icon_tuner_tab_wifi, R.string.icon_tuner_tab_other),
)

internal class FunctionRow(val id: String, val item: SearchItem, val title: String, val path: String,
    private val description: String, val spec: SettingSpec?, val options: List<SettingOption>) {

    /** An exact token, or the text of an option as shown to the user. */
    fun decode(value: String): Any? = spec!!.decode(value)
        ?: options.singleOrNull { it.label.equals(value.trim(), ignoreCase = true) }?.let { spec.decode(it.value) }

    fun label(value: String) = options.firstOrNull { it.value == value }?.label

    val accepted get() = when {
        options.isNotEmpty() -> options.joinToString { "${it.value} (${it.label})" }
        spec!!.format.type == "switch" -> "true, false"
        else -> spec.format.range
    }

    fun requires(values: Map<String, *>, catalog: FunctionCatalog): String? = spec!!.unmet(values)
        .joinToString("; ") { needed ->
            val parent = catalog.byId[needed.parent]
            val wanted = needed.values.joinToString(" or ") { token -> parent?.takeIf { it.spec != null }?.label(token)
                ?.let { "$token ($it)" } ?: token }
            "${needed.parent} = $wanted" + parent?.let { " [${it.path}]" }.orEmpty()
        }.ifEmpty { null }

    /** [values] is null while the settings backend is unavailable. */
    fun setting(values: Map<String, *>?, catalog: FunctionCatalog): Setting {
        val value = if (spec == null || values == null) null else spec.encode(values)
        return Setting(id, title, path, describe(values, catalog), spec?.format?.type ?: "page", value, value?.let(::label),
            options, spec?.format?.range?.ifEmpty { null }, if (spec == null || values == null) null else requires(values, catalog))
    }

    fun brief(values: Map<String, *>): SettingValue {
        val value = spec!!.encode(values)
        return SettingValue(id, path, value, label(value))
    }

    /** Lock-screen text switches only select a category; the list mode decides what selecting means. */
    private fun describe(values: Map<String, *>?, catalog: FunctionCatalog): String {
        if (spec?.key != SystemUiSettingsKeys.KEY_LOCKSCREEN_BOTTOM_TEXT_MASK || values == null) return description
        val mode = catalog.byId.getValue(SystemUiSettingsKeys.KEY_LOCKSCREEN_BOTTOM_TEXT_MODE)
        val current = mode.spec!!.encode(values)
        return listOf(description, "${mode.title}: ${mode.label(current)}").filter { it.isNotBlank() }.joinToString(" · ")
    }
}

internal class FunctionCatalog private constructor(context: Context) {
    val rows: List<FunctionRow> = resolveSearchItems(context, extraEntries).map { item -> row(context, item) }
    val byId = rows.associateBy { it.id }
    val writable = rows.filter { it.spec != null }
    private val index = buildIndex(context)

    fun find(id: String) = byId[id]
        ?: throw AppFunctionInvalidArgumentException("Unknown setting '$id'. Use searchSettings or listSettings to get IDs.")

    fun editable(id: String) = find(id).also {
        if (it.spec == null) throw AppFunctionInvalidArgumentException(
            "'$id' has no readable value here. Use openSetting so the user can change it on ${it.path}.")
    }

    fun search(query: String, limit: Int): List<FunctionRow> {
        byId[query.trim()]?.let { return listOf(it) }
        return index.search(query, limit).map(rows::get)
    }

    private fun row(context: Context, item: SearchItem): FunctionRow {
        val entry = item.entry
        val spec = functionSettings[entry]
        val title = item.title.withoutPlaceholders()
        val group = functionGroups[entry.title]?.let(context::getString)
        val tab = tabTitles[entry.route]?.getOrNull(entry.tab)?.let(context::getString)
        val path = listOfNotNull(item.page, tab, item.section.ifBlank { group }, title).filter { it.isNotBlank() }
            .fold(emptyList<String>()) { parts, part -> if (parts.lastOrNull() == part) parts else parts + part }
            .joinToString(" > ")
        return FunctionRow(spec?.id ?: SearchHistory.entryKey(context.resources, entry), item, title, path,
            item.summary.withoutPlaceholders(), spec,
            spec?.format?.options.orEmpty().map { SettingOption(it.token, it.label(context)) })
    }

    /** Rows are searchable in the device language, English and Chinese, whatever the caller asks in. */
    private fun buildIndex(context: Context): FunctionSearch {
        val current = context.resources.configuration.locales[0]
        val languages = listOf(rows) + listOf(Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE)
            .filter { it.language != current.language || it.country.isNotEmpty() && it.country != current.country }
            .map { locale ->
                val localized = context.createConfigurationContext(
                    Configuration(context.resources.configuration).apply { setLocale(locale) })
                resolveSearchItems(localized, extraEntries).map { row(localized, it) }
            }
        return FunctionSearch(rows.indices.map { position ->
            val variants = languages.map { it[position] }
            FunctionSearch.Document(variants.joinToString("\n") { it.title }, variants.joinToString("\n") { it.path },
                rows[position].id + "\n" + variants.joinToString("\n") { row ->
                    row.item.summary + "\n" + row.options.joinToString("\n") { it.label }
                })
        })
    }

    companion object {
        private var cached: Pair<Configuration, FunctionCatalog>? = null

        /** Built once per configuration: resolving every row in three languages is not free. */
        @Synchronized fun get(context: Context): FunctionCatalog {
            val application = context.applicationContext
            val configuration = Configuration(application.resources.configuration)
            cached?.let { (built, catalog) -> if (built.locales == configuration.locales) return catalog }
            return FunctionCatalog(application).also { cached = configuration to it }
        }

        /** Some titles are format strings with the live value ("Time size: %1$d%%"). */
        private fun String.withoutPlaceholders() = replace(Regex("\\s*[:：]?\\s*%(\\d+\\$)?[ds](%%)?"), "").trim()
    }
}
