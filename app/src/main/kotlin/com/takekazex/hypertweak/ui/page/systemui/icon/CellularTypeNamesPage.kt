package com.takekazex.hypertweak.ui.page.systemui.icon

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.CellularTypeNames
import com.takekazex.hypertweak.settings.contract.IconSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.AppTextButton as TextButton
import com.takekazex.hypertweak.ui.chrome.appPageScroll
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.takekazex.hypertweak.ui.chrome.SwitchPreference

/**
 * Per-network-type label overrides behind the icon tuner's 自定义类型文字 row.
 *
 * Each row edits one entry of the host's `mobileTypeName` table ([CellularTypeNames]); an empty
 * entry keeps the host text, so only the rewritten types change. The legacy single value (one text
 * for every type) shows up here as the same text on every row and is expanded on the first edit.
 * Writes go through the settings store, and the runtime dispatcher refreshes the living icons.
 */
@Composable
fun CellularTypeNamesPage(onBack: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    val scrollBehavior = MiuixScrollBehavior()
    // Reset/restore swaps every stored value, so the page state is rebuilt with it.
    key(settingsStore.backup.settingsEpochForUi()) {
        var enabled by rememberStoredSetting(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM, settingsStore::putBoolean) {
            settingsStore.getBoolean(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM, false)
        }
        var stored by rememberStoredSetting(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM_VAL, settingsStore::putString) {
            settingsStore.getString(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM_VAL, "")
        }
        val overrides = CellularTypeNames.parse(stored)

        AppPage(
            title = stringResource(R.string.icon_cellular_type_custom),
            onBack = onBack,
            backContentDescription = stringResource(R.string.icon_back),
            scrollBehavior = scrollBehavior,
        ) { padding ->
            Column(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .appPageScroll(scrollBehavior)
                    .verticalScroll(rememberScrollState(), overscrollEffect = null)
            ) {
                Spacer(Modifier.height(padding.calculateTopPadding() + 8.dp))

                AppSection {
                    SwitchPreference(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        title = stringResource(R.string.icon_cellular_type_custom_enable),
                        summary = stringResource(R.string.icon_cellular_type_custom_enable_summary)
                    )
                }

                AppSection(title = stringResource(R.string.icon_cellular_type_custom_types)) {
                    val hint = stringResource(R.string.icon_cellular_type_custom_hint)
                    CellularTypeNames.types.forEach { type ->
                        val hostText = type.hostDefault.ifEmpty { stringResource(R.string.icon_cellular_type_custom_host_blank) }
                        IconTextPreference(
                            title = type.label,
                            value = overrides?.get(type.index).orEmpty(),
                            enabled = enabled,
                            hint = hint,
                            placeholder = stringResource(R.string.icon_cellular_type_custom_follow, hostText)
                        ) { stored = CellularTypeNames.withOverride(stored, type.index, it) }
                    }
                    TextButton(
                        text = stringResource(R.string.icon_cellular_type_custom_reset),
                        enabled = enabled && overrides != null,
                        onClick = { stored = "" },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }

                Spacer(Modifier.height(padding.calculateBottomPadding() + 24.dp))
            }
        }
    }
}
