package com.takekazex.hypertweak.ui.page.launcher

import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference

@Composable
internal fun LauncherEntryPreferences() {
    val context = LocalContext.current
    val store = LocalAppSettingsStore.current
    var expanded by rememberStoredSetting(PlatformSettingsKeys.KEY_LAUNCHER_SHORTCUT_MANAGEMENT, store::putBoolean) {
        store.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_SHORTCUT_MANAGEMENT, false)
    }
    AppSection(title = stringResource(R.string.desktop_entries)) {
        SwitchPreference(
            checked = expanded, onCheckedChange = { expanded = it },
            title = stringResource(R.string.desktop_shortcut_unlock),
            summary = stringResource(R.string.desktop_shortcut_unlock_summary),
        )
        ArrowPreference(title = stringResource(R.string.desktop_shortcut_management), onClick = {
            val intent = Intent("com.miui.home.settings.action.ALL_HIDE_APP_SETTINGS").setPackage("com.miui.home")
            runCatching { context.startActivity(intent) }.onFailure {
                Toast.makeText(context, R.string.desktop_shortcut_unavailable, Toast.LENGTH_SHORT).show()
            }
        })
    }
}
