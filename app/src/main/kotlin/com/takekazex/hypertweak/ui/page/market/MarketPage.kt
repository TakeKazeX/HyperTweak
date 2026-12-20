package com.takekazex.hypertweak.ui.page.market

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.MarketSettingsKeys as Keys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.AppDropdownPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import com.takekazex.hypertweak.ui.components.MiuixExpandableContent
import com.takekazex.hypertweak.ui.page.platform.PurificationAppPage
import top.yukonga.miuix.kmp.basic.SmallTitle

/** Bottom-bar switches; every entry hides one host tab and defaults off. */
private val tabSwitches = listOf(
    Triple(Keys.KEY_MARKET_HIDE_TAB_HOME, R.string.market_tab_home, R.string.market_tab_home_summary),
    Triple(Keys.KEY_MARKET_HIDE_TAB_GAME, R.string.market_tab_game, null),
    Triple(Keys.KEY_MARKET_HIDE_TAB_RANK, R.string.market_tab_rank, null),
    Triple(Keys.KEY_MARKET_HIDE_TAB_SOFTWARE, R.string.market_tab_software, null),
    Triple(Keys.KEY_MARKET_HIDE_TAB_AGENT, R.string.market_tab_agent, null),
    Triple(Keys.KEY_MARKET_HIDE_TAB_ASSEMBLE, R.string.market_tab_assemble, null),
    Triple(Keys.KEY_MARKET_HIDE_TAB_QUICK_GAME, R.string.market_tab_quick_game, null),
    Triple(Keys.KEY_MARKET_HIDE_TAB_SHORT_PLAY, R.string.market_tab_short_play, null),
    Triple(Keys.KEY_MARKET_HIDE_TAB_MINE, R.string.market_tab_mine, R.string.market_tab_mine_summary),
)

@Composable
internal fun MarketPage(onBack: () -> Unit) {
    PurificationAppPage(stringResource(R.string.market_title), Keys.PACKAGE, onBack) {
        val store = LocalAppSettingsStore.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value
        val debugRevision by com.takekazex.hypertweak.util.diagnostics.DebugSettingsEvents.revision.collectAsStateWithLifecycle()
        var values by remember { mutableStateOf(Keys.booleanKeys.associateWith { store.getBoolean(it, false) }) }
        var defaultPage by remember { mutableIntStateOf(store.getInt(Keys.KEY_MARKET_DEFAULT_PAGE, Keys.DEFAULT_PAGE_HOME).coerceIn(Keys.DEFAULT_PAGE_HOME, Keys.DEFAULT_PAGE_UPDATE)) }
        LaunchedEffect(lifecycle, debugRevision) {
            if (lifecycle == Lifecycle.State.RESUMED) {
                values = Keys.booleanKeys.associateWith { store.getBoolean(it, false) }
                defaultPage = store.getInt(Keys.KEY_MARKET_DEFAULT_PAGE, Keys.DEFAULT_PAGE_HOME).coerceIn(Keys.DEFAULT_PAGE_HOME, Keys.DEFAULT_PAGE_UPDATE)
            }
        }
        @Composable
        fun option(key: String, title: Int, summary: Int? = null) {
            SwitchPreference(
                checked = values[key] == true,
                onCheckedChange = { checked ->
                    store.putBoolean(key, checked)
                    values = values + (key to checked)
                },
                title = stringResource(title),
                summary = summary?.let { stringResource(it) },
            )
        }

        AppSection(title = stringResource(R.string.market_options)) {
            AppDropdownPreference(
                items = listOf(
                    stringResource(R.string.market_default_page_home),
                    stringResource(R.string.market_default_page_mine),
                    stringResource(R.string.market_default_page_update),
                ),
                selectedIndex = defaultPage,
                title = stringResource(R.string.market_default_page),
                summary = stringResource(R.string.market_default_page_summary),
                onSelectedIndexChange = { selected ->
                    defaultPage = selected
                    store.putInt(Keys.KEY_MARKET_DEFAULT_PAGE, selected)
                },
            )
            option(Keys.KEY_MARKET_HOME, R.string.market_home, R.string.market_home_summary)
            option(Keys.KEY_MARKET_SEARCH_SUGGEST, R.string.market_search_suggest, R.string.market_search_suggest_summary)
            option(Keys.KEY_MARKET_MINE, R.string.market_mine, R.string.market_mine_summary)
            option(Keys.KEY_MARKET_UPDATE, R.string.market_update, R.string.market_update_summary)
        }
        AppSection(title = stringResource(R.string.market_details)) {
            option(Keys.KEY_MARKET_DETAIL, R.string.market_detail, R.string.market_detail_summary)
            option(Keys.KEY_MARKET_VIDEO, R.string.market_video, R.string.market_video_summary)
        }
        AppSection(title = stringResource(R.string.market_alerts)) {
            option(Keys.KEY_MARKET_SPLASH, R.string.market_splash, R.string.market_splash_summary)
            option(Keys.KEY_MARKET_PUSH_DIALOG, R.string.market_push_dialog, R.string.market_push_dialog_summary)
            option(Keys.KEY_MARKET_MARKETING_ICON, R.string.market_marketing_icon, R.string.market_marketing_icon_summary)
        }
        var expanded by rememberSaveable { mutableStateOf(false) }
        AppSection(title = stringResource(R.string.market_navigation)) {
            ArrowPreference(
                title = stringResource(R.string.market_tabs),
                summary = stringResource(R.string.market_tabs_count, tabSwitches.count { values[it.first] == true }),
                onClick = { expanded = !expanded },
            )
            MiuixExpandableContent(visible = expanded) {
                tabSwitches.forEach { (key, title, summary) -> option(key, title, summary) }
            }
        }
        SmallTitle(stringResource(R.string.market_live_summary))
    }
}
