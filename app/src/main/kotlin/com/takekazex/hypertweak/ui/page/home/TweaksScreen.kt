package com.takekazex.hypertweak.ui.page.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSearchAction
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.util.restart.RestartScopeSelection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun TweaksScreenContent(
    padding: PaddingValues,
    onNavigateToSearch: (() -> Unit)?,
    onNavigateToSystemLauncher: () -> Unit,
    onNavigateToSystemUi: () -> Unit,
    onNavigateToPhrase: () -> Unit,
    onNavigateToSms: () -> Unit,
    onNavigateToScreenRecorder: () -> Unit,
    onNavigateToScreenshot: () -> Unit,
    onNavigateToFlip: () -> Unit,
    onNavigateToDownloadManager: () -> Unit,
    onNavigateToSecurityCenter: () -> Unit,
    onNavigateToAospRestore: () -> Unit,
    onNavigateToSystemFramework: () -> Unit,
    onNavigateToGoogleServices: () -> Unit,
    onNavigateToCameraWatermark: () -> Unit,
    onNavigateToPurification: () -> Unit,
    onNavigateToSystemSettings: () -> Unit,
    onNavigateToPersonalAssistant: () -> Unit,
    onNavigateToBluetooth: () -> Unit,
    onNavigateToPowerKeeper: () -> Unit,
    onNavigateToGameEnhance: () -> Unit,
) {
    AppScrollPage(
        title = stringResource(R.string.tweaks_features),
        onBack = null,
        bottomInset = padding.calculateBottomPadding(),
        actions = { onNavigateToSearch?.let { AppSearchAction(onClick = it) } },
    ) {
        // Group all app-scoped tweaks in one per-app list, each carrying its target app icon.
        AppSection(title = stringResource(R.string.tweaks_system_components_title)) {
            ArrowPreference(
                title = stringResource(R.string.settings_system_ui),
                summary = stringResource(R.string.settings_system_ui_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = RestartScopeSelection.PACKAGE_SYSTEM_UI,
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.settings_system_ui),
                    )
                },
                onClick = onNavigateToSystemUi,
            )
            ArrowPreference(
                title = stringResource(R.string.settings_launcher_section),
                summary = stringResource(R.string.settings_launcher_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = "com.miui.home",
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.settings_launcher_section),
                    )
                },
                onClick = onNavigateToSystemLauncher,
            )
            ArrowPreference(
                title = stringResource(R.string.force_screenshot_section),
                summary = stringResource(R.string.system_framework_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = "android",
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.force_screenshot_section),
                    )
                },
                onClick = onNavigateToSystemFramework,
            )
            ArrowPreference(
                title = stringResource(R.string.system_settings_app_title),
                summary = stringResource(R.string.system_settings_app_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = RestartScopeSelection.PACKAGE_SETTINGS,
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.system_settings_app_title),
                    )
                },
                onClick = onNavigateToSystemSettings,
            )
            ArrowPreference(
                title = stringResource(R.string.tweaks_security_center_title),
                summary = stringResource(R.string.tweaks_security_center_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = RestartScopeSelection.PACKAGE_SECURITY_CENTER,
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.tweaks_security_center_title),
                    )
                },
                onClick = onNavigateToSecurityCenter,
            )
            ArrowPreference(
                title = stringResource(R.string.camera_unlock_title),
                summary = stringResource(R.string.tweaks_camera_watermark_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = RestartScopeSelection.PACKAGE_CAMERA,
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.camera_unlock_title),
                    )
                },
                onClick = onNavigateToCameraWatermark,
            )
            ArrowPreference(
                title = stringResource(R.string.screenshot_section),
                summary = stringResource(R.string.screenshot_page_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = "com.miui.screenshot",
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.screenshot_section),
                    )
                },
                onClick = onNavigateToScreenshot,
            )
            ArrowPreference(
                title = stringResource(R.string.screen_recorder_title),
                summary = stringResource(R.string.screen_recorder_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = com.takekazex.hypertweak.settings.contract.ScreenRecorderSettingsKeys.PACKAGE,
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.screen_recorder_title),
                    )
                },
                onClick = onNavigateToScreenRecorder,
            )
            ArrowPreference(
                title = stringResource(R.string.phrase_title),
                summary = stringResource(R.string.phrase_page_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = com.takekazex.hypertweak.settings.contract.PhraseSettingsKeys.PACKAGE,
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.phrase_title),
                    )
                },
                onClick = onNavigateToPhrase,
            )
            ArrowPreference(
                title = stringResource(R.string.sms_title),
                summary = stringResource(R.string.sms_auto_copy_title),
                startAction = {
                    ApplicationIcon(
                        packageName = "com.android.mms",
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.sms_title),
                    )
                },
                onClick = onNavigateToSms,
            )
            ArrowPreference(
                title = stringResource(R.string.download_manager_title),
                summary = stringResource(R.string.download_manager_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = RestartScopeSelection.PACKAGE_DOWNLOADS_UI,
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.download_manager_title),
                    )
                },
                onClick = onNavigateToDownloadManager,
            )
            val context = LocalContext.current
            val flip = remember(context) { com.takekazex.hypertweak.util.device.FlipDevice.isFlip(context) }
            if (flip) {
                ArrowPreference(
                    title = stringResource(R.string.flip_title),
                    summary = stringResource(R.string.flip_page_summary),
                    startAction = {
                        ApplicationIcon(
                            packageName = com.takekazex.hypertweak.settings.contract.FlipSettingsKeys.PACKAGE,
                            modifier = Modifier.padding(end = 6.dp),
                            contentDescription = stringResource(R.string.flip_title),
                        )
                    },
                    onClick = onNavigateToFlip,
                )
            }
            ArrowPreference(
                title = stringResource(R.string.tweaks_personal_assistant_title),
                summary = stringResource(R.string.tweaks_personal_assistant_menu_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = "com.miui.personalassistant",
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.tweaks_personal_assistant_title),
                    )
                },
                onClick = onNavigateToPersonalAssistant,
            )
            ArrowPreference(
                title = stringResource(R.string.tweaks_bluetooth_title),
                summary = stringResource(R.string.tweaks_bluetooth_menu_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = "com.xiaomi.bluetooth",
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.tweaks_bluetooth_title),
                    )
                },
                onClick = onNavigateToBluetooth,
            )
            ArrowPreference(
                title = stringResource(R.string.tweaks_powerkeeper_title),
                summary = stringResource(R.string.tweaks_powerkeeper_menu_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = "com.miui.powerkeeper",
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.tweaks_powerkeeper_title),
                    )
                },
                onClick = onNavigateToPowerKeeper,
            )
            ArrowPreference(
                title = stringResource(R.string.game_enhance_title),
                summary = stringResource(R.string.game_enhance_menu_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = com.takekazex.hypertweak.settings.contract.GameEnhanceKeys.PACKAGE,
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.game_enhance_title),
                    )
                },
                onClick = onNavigateToGameEnhance,
            )
            ArrowPreference(
                title = stringResource(R.string.tweaks_system_core_title),
                summary = stringResource(R.string.tweaks_system_core_summary),
                startAction = {
                    ApplicationIcon(
                        packageName = RestartScopeSelection.PACKAGE_GMS,
                        modifier = Modifier.padding(end = 6.dp),
                        contentDescription = stringResource(R.string.tweaks_system_core_title),
                    )
                },
                onClick = onNavigateToGoogleServices,
            )
        }

        // Cross-app feature suites that span multiple system packages.
        AppSection(title = stringResource(R.string.tweaks_cross_app_title)) {
            ArrowPreference(
                title = stringResource(R.string.settings_aosp_restore),
                summary = stringResource(R.string.settings_aosp_restore_summary),
                onClick = onNavigateToAospRestore,
            )
            ArrowPreference(
                title = stringResource(R.string.purification_title),
                summary = stringResource(R.string.purification_summary),
                onClick = onNavigateToPurification,
            )
        }
    }
}

/** Loads the target component's launcher icon without blocking the Compose main thread. */
@Composable
internal fun ApplicationIcon(
    packageName: String,
    modifier: Modifier = Modifier,
    contentDescription: String,
) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(initialValue = null, packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager
                    .getApplicationIcon(packageName)
                    .toBitmap(96, 96)
                    .asImageBitmap()
            }.getOrNull()
        }
    }

    val resolvedIcon = icon
    if (resolvedIcon != null) {
        Image(
            bitmap = resolvedIcon,
            contentDescription = contentDescription,
            modifier = modifier.size(32.dp),
        )
    } else {
        // Keep the slot stable while the package icon is unavailable without substituting a
        // module or semantic icon.
        Spacer(modifier = modifier.size(32.dp))
    }
}
