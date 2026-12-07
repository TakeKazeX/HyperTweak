package com.takekazex.hypertweak.ui.page.platform

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.components.scope.MissingScopeCard
import top.yukonga.miuix.kmp.basic.*

/** Shared shell for app-specific purification pages, with page-local scope guidance. */
@Composable
internal fun PurificationAppPage(title: String, packageName: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    AppScrollPage(
        title = title,
        onBack = onBack,
        backContentDescription = stringResource(R.string.settings_system_ui_back),
        scrollState = scrollState,
    ) {
        MissingScopeCard(packageName)
        content()
    }
}

@Composable
internal fun CommunityPage(onBack: () -> Unit) {
    PurificationAppPage(stringResource(R.string.community_title), "com.xiaomi.vipaccount", onBack) { CommunitySection() }
}

internal const val XIAOMI_SEARCH_PACKAGE = "com.android.quicksearchbox"

@Composable
internal fun XiaomiSearchPage(onBack: () -> Unit) {
    PurificationAppPage(stringResource(R.string.xiaomi_search_title), XIAOMI_SEARCH_PACKAGE, onBack) {
        val settings = LocalAppSettingsStore.current
        var extraEngines by rememberStoredSetting(PlatformSettingsKeys.KEY_QSB_EXTRA_ENGINES, settings::putBoolean) {
            settings.getBoolean(PlatformSettingsKeys.KEY_QSB_EXTRA_ENGINES, false)
        }
        var blockRefresh by rememberStoredSetting(PlatformSettingsKeys.KEY_QSB_BLOCK_ENGINE_REFRESH, settings::putBoolean) {
            settings.getBoolean(PlatformSettingsKeys.KEY_QSB_BLOCK_ENGINE_REFRESH, false)
        }
        AppSection(title = stringResource(R.string.xiaomi_search_engines_section)) {
            SwitchPreference(
                checked = extraEngines,
                onCheckedChange = { extraEngines = it },
                title = stringResource(R.string.xiaomi_search_extra_engines_title),
                summary = stringResource(R.string.xiaomi_search_extra_engines_summary),
            )
            SwitchPreference(
                checked = blockRefresh,
                onCheckedChange = { blockRefresh = it },
                title = stringResource(R.string.xiaomi_search_block_refresh_title),
                summary = stringResource(R.string.xiaomi_search_block_refresh_summary),
            )
        }
    }
}
