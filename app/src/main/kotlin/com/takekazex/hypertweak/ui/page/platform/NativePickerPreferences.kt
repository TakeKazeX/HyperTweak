package com.takekazex.hypertweak.ui.page.platform

import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.chrome.SwitchPreference

@Composable
internal fun NativePickerPreferences() {
    val settingsStore = LocalAppSettingsStore.current
    var photo by remember { mutableStateOf(settingsStore.platform.nativePickerEnabled(PlatformSettingsKeys.KEY_NATIVE_PHOTO_PICKER)) }
    var file by remember { mutableStateOf(settingsStore.platform.nativePickerEnabled(PlatformSettingsKeys.KEY_NATIVE_FILE_PICKER)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value
    LaunchedEffect(lifecycle) {
        if (lifecycle == Lifecycle.State.RESUMED) {
            photo = settingsStore.platform.nativePickerEnabled(PlatformSettingsKeys.KEY_NATIVE_PHOTO_PICKER)
            file = settingsStore.platform.nativePickerEnabled(PlatformSettingsKeys.KEY_NATIVE_FILE_PICKER)
        }
    }
    SwitchPreference(
        checked = photo,
        onCheckedChange = {
            photo = it
            settingsStore.putBoolean(PlatformSettingsKeys.KEY_NATIVE_PHOTO_PICKER, it)
        },
        title = stringResource(R.string.native_photo_picker_title),
        summary = stringResource(R.string.native_photo_picker_summary)
    )
    SwitchPreference(
        checked = file,
        onCheckedChange = {
            file = it
            settingsStore.putBoolean(PlatformSettingsKeys.KEY_NATIVE_FILE_PICKER, it)
        },
        title = stringResource(R.string.native_file_picker_title),
        summary = stringResource(R.string.native_file_picker_summary)
    )
}
