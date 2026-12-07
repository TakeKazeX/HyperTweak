package com.takekazex.hypertweak.ui.page.platform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.byValue
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettings
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.chrome.AppOverlayDialog as OverlayDialog
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.AppTextButton as TextButton
import com.takekazex.hypertweak.ui.chrome.AppTextField
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import com.takekazex.hypertweak.ui.components.MiuixExpandableContent
import com.takekazex.hypertweak.ui.components.scope.MissingScopeCard
import com.takekazex.hypertweak.ui.page.display.DisplayControls
import com.takekazex.hypertweak.ui.page.wifi.WifiDetailsControls
import top.yukonga.miuix.kmp.basic.ButtonDefaults

/** Settings app tweaks (Features tab → Settings): Wi-Fi details and Display controls. */
@Composable
fun SystemSettingsPage(onBack: () -> Unit) {
    AppScrollPage(
        title = stringResource(R.string.system_settings_app_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.aosp_back),
    ) {
        MissingScopeCard("com.android.settings")
        WifiDetailsControls()
        DisplayControls()
    }
}

/** Smart Assistant app tweaks (Features tab → Smart Assistant). */
@Composable
fun PersonalAssistantPage(onBack: () -> Unit) {
    val appSettings = LocalAppSettings.current
    AppScrollPage(
        title = stringResource(R.string.tweaks_personal_assistant_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.aosp_back),
    ) {
        MissingScopeCard("com.miui.personalassistant")
        AppSection(title = stringResource(R.string.tweaks_personal_assistant_title)) {
            SwitchPreference(
                checked = appSettings.paModelSpoofEnabled,
                onCheckedChange = { appSettings.paModelSpoofEnabled = it },
                title = stringResource(R.string.settings_pa_model_spoof_title),
                summary = stringResource(R.string.settings_pa_model_spoof_summary),
            )
            MiuixExpandableContent(visible = appSettings.paModelSpoofEnabled) {
                ModelSpoofValuesRow()
            }
        }
    }
}

/** Bluetooth Extension tweaks (Features tab → Bluetooth). */
@Composable
fun BluetoothPage(onBack: () -> Unit) {
    val appSettings = LocalAppSettings.current
    AppScrollPage(
        title = stringResource(R.string.tweaks_bluetooth_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.aosp_back),
    ) {
        MissingScopeCard("com.xiaomi.bluetooth")
        AppSection(title = stringResource(R.string.tweaks_bluetooth_title)) {
            SwitchPreference(
                checked = appSettings.disableSpatialAudio,
                onCheckedChange = { appSettings.disableSpatialAudio = it },
                title = stringResource(R.string.tweaks_block_spatial_audio_title),
                summary = stringResource(R.string.tweaks_block_spatial_audio_summary),
            )
            SwitchPreference(
                checked = appSettings.forceAdaptiveAnc,
                onCheckedChange = { appSettings.forceAdaptiveAnc = it },
                title = stringResource(R.string.tweaks_force_adaptive_anc_title),
                summary = stringResource(R.string.tweaks_force_adaptive_anc_summary),
            )
        }
    }
}

/** Battery & Performance (PowerKeeper) tweaks (Features tab → Battery & performance). */
@Composable
fun PowerKeeperPage(onBack: () -> Unit) {
    val appSettings = LocalAppSettings.current
    AppScrollPage(
        title = stringResource(R.string.tweaks_powerkeeper_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.aosp_back),
    ) {
        MissingScopeCard("com.miui.powerkeeper")
        AppSection(title = stringResource(R.string.tweaks_powerkeeper_title)) {
            SwitchPreference(
                checked = appSettings.powerKeeperBlockWhitelistRestore,
                onCheckedChange = { appSettings.powerKeeperBlockWhitelistRestore = it },
                title = stringResource(R.string.powerkeeper_block_whitelist_restore_title),
                summary = stringResource(R.string.powerkeeper_block_whitelist_restore_summary),
            )
        }
    }
}

@Composable
private fun ModelSpoofValuesRow() {
    val settingsStore = LocalAppSettingsStore.current
    var editing by remember { mutableStateOf(false) }
    var displayModel by remember {
        mutableStateOf(settingsStore.getString(PlatformSettingsKeys.KEY_PA_MODEL_SPOOF_MODEL, PlatformSettingsKeys.DEFAULT_PA_MODEL_SPOOF_MODEL))
    }
    var displayDevice by remember {
        mutableStateOf(settingsStore.getString(PlatformSettingsKeys.KEY_PA_MODEL_SPOOF_DEVICE, PlatformSettingsKeys.DEFAULT_PA_MODEL_SPOOF_DEVICE))
    }
    val modelInput = remember { TextFieldState(displayModel) }
    val deviceInput = remember { TextFieldState(displayDevice) }

    ArrowPreference(
        title = stringResource(R.string.settings_pa_model_spoof_values_title),
        summary = stringResource(R.string.settings_pa_model_spoof_values_summary, displayModel, displayDevice),
        onClick = {
            modelInput.setTextAndPlaceCursorAtEnd(displayModel)
            deviceInput.setTextAndPlaceCursorAtEnd(displayDevice)
            editing = true
        },
    )
    OverlayDialog(
        show = editing,
        title = stringResource(R.string.settings_pa_model_spoof_values_title),
        summary = stringResource(R.string.settings_pa_model_spoof_dialog_summary),
        onDismissRequest = { editing = false },
        content = {
            AppTextField(
                modifier = Modifier.padding(bottom = 8.dp),
                state = modelInput,
                lineLimits = TextFieldLineLimits.SingleLine,
                label = stringResource(R.string.settings_pa_model_spoof_model_label),
                inputTransformation = InputTransformation.byValue { _, proposed -> proposed.trim() },
            )
            AppTextField(
                modifier = Modifier.padding(bottom = 16.dp),
                state = deviceInput,
                lineLimits = TextFieldLineLimits.SingleLine,
                label = stringResource(R.string.settings_pa_model_spoof_device_label),
                inputTransformation = InputTransformation.byValue { _, proposed -> proposed.trim() },
            )
            Row(horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(
                    text = stringResource(R.string.scale_cancel),
                    onClick = { editing = false },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                TextButton(
                    text = stringResource(R.string.scale_ok),
                    onClick = {
                        displayModel = modelInput.text.toString()
                        displayDevice = deviceInput.text.toString()
                        settingsStore.putString(PlatformSettingsKeys.KEY_PA_MODEL_SPOOF_MODEL, displayModel)
                        settingsStore.putString(PlatformSettingsKeys.KEY_PA_MODEL_SPOOF_DEVICE, displayDevice)
                        editing = false
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        },
    )
}
