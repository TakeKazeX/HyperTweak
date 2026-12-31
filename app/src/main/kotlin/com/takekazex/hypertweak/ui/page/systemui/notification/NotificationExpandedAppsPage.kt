package com.takekazex.hypertweak.ui.page.systemui.notification

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.components.AppSelectionPage

@Composable
fun NotificationExpandedAppsPage(onBack: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    AppSelectionPage(
        title = stringResource(R.string.settings_notification_expanded_apps_title),
        hint = stringResource(R.string.settings_notification_expanded_apps_hint),
        initialSelected = remember { settingsStore.getStringSet(SystemUiSettingsKeys.KEY_NOTIFICATION_EXPANDED_APPS) },
        onSelectionChange = { settingsStore.putStringSet(SystemUiSettingsKeys.KEY_NOTIFICATION_EXPANDED_APPS, it) },
        onBack = onBack,
    )
}
