package com.takekazex.hypertweak.ui.page.systemui.controlcenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.IconSettingsKeys
import com.takekazex.hypertweak.settings.contract.PrivacyIndicatorPolicy
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.components.AppSelectionPage
import com.takekazex.hypertweak.ui.page.systemui.icon.decodeIconSettings

@Composable
fun PrivacyExcludedAppsPage(onBack: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    AppSelectionPage(
        title = stringResource(R.string.privacy_indicator_excluded_apps),
        hint = stringResource(R.string.privacy_indicator_excluded_apps_hint),
        initialSelected = remember { decodeIconSettings(settingsStore).controlCenter.privacyExcludedApps },
        onSelectionChange = {
            settingsStore.putStringSet(
                IconSettingsKeys.KEY_ICON_PRIVACY_EXCLUDED_APPS,
                PrivacyIndicatorPolicy.normalizeExcludedApps(it),
            )
        },
        onBack = onBack,
    )
}
