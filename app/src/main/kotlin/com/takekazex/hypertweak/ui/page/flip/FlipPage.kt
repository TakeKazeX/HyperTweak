package com.takekazex.hypertweak.ui.page.flip

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.FlipSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.components.scope.MissingScopeCard
import com.takekazex.hypertweak.ui.chrome.SwitchPreference

/** Flip-phone outer screen. Only reachable on devices that ship the outer-screen launcher. */
@Composable
internal fun FlipPage(onBack: () -> Unit) {
    val settings = LocalAppSettingsStore.current
    val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    var allApps by rememberStoredSetting(FlipSettingsKeys.KEY_OUTER_SCREEN_ALL_APPS, settings::putBoolean) {
        settings.getBoolean(FlipSettingsKeys.KEY_OUTER_SCREEN_ALL_APPS, false)
    }
    AppScrollPage(
        title = stringResource(R.string.flip_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.settings_system_ui_back),
        scrollState = scrollState,
    ) {
        MissingScopeCard(FlipSettingsKeys.PACKAGE, "system")
        AppSection(title = stringResource(R.string.flip_outer_screen_section)) {
            SwitchPreference(
                checked = allApps,
                onCheckedChange = { allApps = it },
                title = stringResource(R.string.flip_outer_screen_all_apps_title),
                summary = stringResource(R.string.flip_outer_screen_all_apps_summary),
            )
        }
    }
}
