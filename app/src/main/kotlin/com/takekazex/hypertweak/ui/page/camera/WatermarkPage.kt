package com.takekazex.hypertweak.ui.page.camera

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.SwitchPreference

/**
 * Unlocks watermark categories in the media editor (相册编辑, `com.miui.mediaeditor`).
 *
 * The switches are read live by the hooks, so a category toggle takes effect the next time the
 * watermark menu is opened. Scope membership is managed separately in LSPosed; the switches do
 * not request or remove scope entries.
 */
/**
 * Watermark-unlock controls without any page chrome, so the combined camera/watermark page can host
 * them inside its own TabRow. [topPadding] / [bottomPadding] are supplied by the host so the body
 * clears the status bar and the navigation bar without a nested Scaffold.
 */
@Composable
fun WatermarkUnlockContent(
    modifier: Modifier,
    topPadding: Dp,
    bottomPadding: Dp
) {
    val settingsStore = LocalAppSettingsStore.current
    var deblur by rememberStoredSetting(PlatformSettingsKeys.KEY_EDITOR_DEBLUR, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_EDITOR_DEBLUR, false)
    }
    var imageVideo by rememberStoredSetting(PlatformSettingsKeys.KEY_EDITOR_IMAGE_VIDEO, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_EDITOR_IMAGE_VIDEO, false)
    }
    var id_photo by rememberStoredSetting(PlatformSettingsKeys.KEY_EDITOR_ID_PHOTO, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_EDITOR_ID_PHOTO, false)
    }
    var agent by rememberStoredSetting(PlatformSettingsKeys.KEY_EDITOR_AGENT, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_EDITOR_AGENT, false)
    }
    var composition by rememberStoredSetting(PlatformSettingsKeys.KEY_EDITOR_COMPOSITION, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_EDITOR_COMPOSITION, false)
    }
    var legend by rememberStoredSetting(PlatformSettingsKeys.KEY_EDITOR_LEGEND, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_EDITOR_LEGEND, false)
    }
    var filters by rememberStoredSetting(PlatformSettingsKeys.KEY_EDITOR_FILTERS, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_EDITOR_FILTERS, false)
    }

    // Local remember-backed state so the switches update instantly; the remote preference write is
    // async and reading Preferences directly in composition made them bounce back.
    var master by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_UNLOCK_MASTER, false)) }
    var camera by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_CAMERA, false)) }
    var leica by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_LEICA, false)) }
    var xiaomi by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_XIAOMI, false)) }
    var redmi by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_REDMI, false)) }
    var poco by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_POCO, false)) }
    var disney1 by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_DISNEY1, false)) }
    var disney2 by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_DISNEY2, false)) }
    var disney3 by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_DISNEY3, false)) }
    var victoria by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_VICTORIA, false)) }
    var lcc by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_LCC, false)) }
    var downloadAll by remember { mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_WM_DOWNLOAD_ALL, false)) }

    fun set(key: String, value: Boolean) {
        settingsStore.putBoolean(key, value)
    }

    Column(modifier = modifier) {
        Spacer(Modifier.height(topPadding + 8.dp))

        AppSection(title = stringResource(R.string.editor_features)) {
            SwitchPreference(
                checked = deblur,
                onCheckedChange = { deblur = it },
                title = stringResource(R.string.editor_deblur),
                summary = stringResource(R.string.editor_deblur_summary),
            )
            SwitchPreference(
                checked = imageVideo,
                onCheckedChange = { imageVideo = it },
                title = stringResource(R.string.editor_image_video),
            )
            SwitchPreference(
                checked = id_photo,
                onCheckedChange = { id_photo = it },
                title = stringResource(R.string.editor_id_photo),
            )
            SwitchPreference(
                checked = agent,
                onCheckedChange = { agent = it },
                title = stringResource(R.string.editor_agent),
            )
            SwitchPreference(
                checked = composition,
                onCheckedChange = { composition = it },
                title = stringResource(R.string.editor_composition),
            )
            SwitchPreference(
                checked = legend,
                onCheckedChange = { legend = it },
                title = stringResource(R.string.editor_legend),
                summary = stringResource(R.string.editor_legend_summary),
            )
            SwitchPreference(
                checked = filters,
                onCheckedChange = { filters = it },
                title = stringResource(R.string.editor_filters),
                summary = stringResource(R.string.editor_filters_summary),
            )
        }

        AppSection(title = stringResource(R.string.watermark_master)) {
            SwitchPreference(
                checked = master,
                onCheckedChange = { enabled ->
                    master = enabled
                    set(PlatformSettingsKeys.KEY_WM_UNLOCK_MASTER, enabled)
                },
                title = stringResource(R.string.watermark_master_title),
                summary = stringResource(R.string.watermark_master_summary)
            )
            SwitchPreference(
                checked = camera,
                onCheckedChange = { enabled ->
                    camera = enabled
                    set(PlatformSettingsKeys.KEY_WM_CAMERA, enabled)
                },
                title = stringResource(R.string.watermark_camera_title),
                summary = stringResource(R.string.watermark_camera_summary)
            )
        }

        AppSection(title = stringResource(R.string.watermark_brand)) {
            SwitchPreference(
                checked = leica,
                onCheckedChange = { enabled ->
                    leica = enabled
                    set(PlatformSettingsKeys.KEY_WM_LEICA, enabled)
                },
                title = stringResource(R.string.watermark_leica_title),
                summary = stringResource(R.string.watermark_leica_summary),
                enabled = master
            )
            SwitchPreference(
                checked = xiaomi,
                onCheckedChange = { enabled ->
                    xiaomi = enabled
                    set(PlatformSettingsKeys.KEY_WM_XIAOMI, enabled)
                },
                title = stringResource(R.string.watermark_xiaomi_title),
                summary = stringResource(R.string.watermark_xiaomi_summary),
                enabled = master
            )
            SwitchPreference(
                checked = redmi,
                onCheckedChange = { enabled ->
                    redmi = enabled
                    set(PlatformSettingsKeys.KEY_WM_REDMI, enabled)
                },
                title = stringResource(R.string.watermark_redmi_title),
                summary = stringResource(R.string.watermark_redmi_summary),
                enabled = master
            )
            SwitchPreference(
                checked = poco,
                onCheckedChange = { enabled ->
                    poco = enabled
                    set(PlatformSettingsKeys.KEY_WM_POCO, enabled)
                },
                title = stringResource(R.string.watermark_poco_title),
                summary = stringResource(R.string.watermark_poco_summary),
                enabled = master
            )
        }

        AppSection(title = stringResource(R.string.watermark_theme)) {
            SwitchPreference(
                checked = disney1,
                onCheckedChange = { enabled ->
                    disney1 = enabled
                    set(PlatformSettingsKeys.KEY_WM_DISNEY1, enabled)
                },
                title = stringResource(R.string.watermark_disney1_title),
                summary = stringResource(R.string.watermark_disney1_summary),
                enabled = master
            )
            SwitchPreference(
                checked = disney2,
                onCheckedChange = { enabled ->
                    disney2 = enabled
                    set(PlatformSettingsKeys.KEY_WM_DISNEY2, enabled)
                },
                title = stringResource(R.string.watermark_disney2_title),
                summary = stringResource(R.string.watermark_disney2_summary),
                enabled = master
            )
            SwitchPreference(
                checked = disney3,
                onCheckedChange = { enabled ->
                    disney3 = enabled
                    set(PlatformSettingsKeys.KEY_WM_DISNEY3, enabled)
                },
                title = stringResource(R.string.watermark_disney3_title),
                summary = stringResource(R.string.watermark_disney3_summary),
                enabled = master
            )
            SwitchPreference(
                checked = victoria,
                onCheckedChange = { enabled ->
                    victoria = enabled
                    set(PlatformSettingsKeys.KEY_WM_VICTORIA, enabled)
                },
                title = stringResource(R.string.watermark_victoria_title),
                summary = stringResource(R.string.watermark_victoria_summary),
                enabled = master
            )
            SwitchPreference(
                checked = lcc,
                onCheckedChange = { enabled ->
                    lcc = enabled
                    set(PlatformSettingsKeys.KEY_WM_LCC, enabled)
                },
                title = stringResource(R.string.watermark_lcc_title),
                summary = stringResource(R.string.watermark_lcc_summary),
                enabled = master
            )
        }

        AppSection(title = stringResource(R.string.watermark_advanced)) {
            SwitchPreference(
                checked = downloadAll,
                onCheckedChange = { enabled ->
                    downloadAll = enabled
                    set(PlatformSettingsKeys.KEY_WM_DOWNLOAD_ALL, enabled)
                },
                title = stringResource(R.string.watermark_download_all_title),
                summary = stringResource(R.string.watermark_download_all_summary),
                enabled = master
            )
        }

        Spacer(Modifier.height(bottomPadding + 24.dp))
    }
}
