package com.takekazex.hypertweak.ui.page.systemui.notification

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.components.AppSelectionPage

@Composable
fun NotificationGroupExemptionsPage(onBack: () -> Unit) {
    val store = LocalAppSettingsStore.current
    val key = PlatformSettingsKeys.KEY_FORCE_GROUP_EXEMPT_APPS
    AppSelectionPage(
        title = stringResource(R.string.settings_notification_group_exemptions_title),
        hint = stringResource(R.string.settings_notification_group_exemptions_hint),
        initialSelected = remember { store.getStringSet(key) },
        onSelectionChange = { store.putStringSet(key, it) },
        onBack = onBack,
    )
}
