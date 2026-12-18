package com.takekazex.hypertweak.ui.page.systemui.controlcenter

import androidx.annotation.StringRes
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.ControlCenterPrivacyPolicy
import com.takekazex.hypertweak.settings.contract.IconSettingsKeys
import com.takekazex.hypertweak.settings.contract.PrivacyIndicatorPolicy
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.chrome.AppDropdownPreference as OverlayDropdownPreference
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.components.MiuixExpandableContent
import com.takekazex.hypertweak.ui.components.dialog.IntValueDialog
import com.takekazex.hypertweak.ui.components.slider.rememberSliderEdit
import com.takekazex.hypertweak.ui.page.systemui.icon.decodeIconSettings
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val privacyPrefsSaver = Saver<SnapshotStateMap<String, Any>, ArrayList<Any>>(
    save = { state ->
        ArrayList<Any>(state.size * 2).apply {
            state.forEach { (key, value) ->
                add(key)
                add(value)
            }
        }
    },
    restore = { values ->
        mutableStateMapOf<String, Any>().apply {
            values.asSequence().chunked(2).forEach { entry ->
                if (entry.size == 2 && entry[0] is String) put(entry[0] as String, entry[1])
            }
        }
    }
)

@Composable
fun PrivacyIndicatorPage(
    onBack: () -> Unit,
    onNavigateToExcludedApps: () -> Unit,
) {
    val settingsStore = LocalAppSettingsStore.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scrollState = rememberScrollState()
    val prefs = rememberSaveable(saver = privacyPrefsSaver) { mutableStateMapOf<String, Any>() }
    var excludedApps by remember {
        mutableStateOf(decodeIconSettings(settingsStore).controlCenter.privacyExcludedApps)
    }
    DisposableEffect(lifecycleOwner, settingsStore) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                excludedApps = decodeIconSettings(settingsStore).controlCenter.privacyExcludedApps
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    fun <T : Any> pref(key: String, default: T): T {
        @Suppress("UNCHECKED_CAST")
        return prefs.getOrPut(key) {
            when (default) {
                is Boolean -> settingsStore.getBoolean(key, default)
                // The decoder migrates legacy hide-privacy keys when the mode key is unset.
                is Int -> if (key == IconSettingsKeys.KEY_ICON_PRIVACY_INDICATOR_MODE) {
                    decodeIconSettings(settingsStore).controlCenter.privacyIndicatorMode
                } else settingsStore.getInt(key, default)
                else -> default
            }
        } as T
    }
    fun changed(key: String, value: Any) {
        prefs[key] = value
        when (value) {
            is Boolean -> settingsStore.putBoolean(key, value)
            is Int -> settingsStore.putInt(key, value)
        }
    }
    val displayMode = pref(
        IconSettingsKeys.KEY_ICON_PRIVACY_INDICATOR_MODE,
        PrivacyIndicatorPolicy.MODE_DEFAULT,
    ).let(PrivacyIndicatorPolicy::normalizeMode)
    val displayModes = listOf(
        stringResource(R.string.privacy_indicator_mode_default),
        stringResource(R.string.privacy_indicator_mode_cc_only),
        stringResource(R.string.privacy_indicator_mode_sb_only),
    )
    AppScrollPage(
        title = stringResource(R.string.settings_privacy_indicator),
        onBack = onBack,
        backContentDescription = stringResource(R.string.icon_back),
        scrollState = scrollState,
    ) {
        AppSection(title = stringResource(R.string.settings_system_ui_section_status_bar)) {
            OverlayDropdownPreference(
                title = stringResource(R.string.privacy_indicator_display_mode),
                items = displayModes,
                selectedIndex = displayMode,
                onSelectedIndexChange = { changed(IconSettingsKeys.KEY_ICON_PRIVACY_INDICATOR_MODE, it) },
            )
            MiuixExpandableContent(visible = displayMode != PrivacyIndicatorPolicy.MODE_CONTROL_CENTER_ONLY) {
                ArrowPreference(
                    title = stringResource(R.string.privacy_indicator_excluded_apps),
                    summary = if (excludedApps.isEmpty()) {
                        stringResource(R.string.privacy_indicator_excluded_apps_summary_empty)
                    } else {
                        pluralStringResource(
                            R.plurals.privacy_indicator_excluded_apps_count,
                            excludedApps.size,
                            excludedApps.size,
                        )
                    },
                    onClick = onNavigateToExcludedApps,
                )
            }
        }
        PrivacyHeaderSection(
            enabled = pref(SystemUiSettingsKeys.KEY_CC_PRIVACY_ENABLED, false),
            centered = pref(SystemUiSettingsKeys.KEY_CC_PRIVACY_CENTER, true),
            background = pref(SystemUiSettingsKeys.KEY_CC_PRIVACY_BACKGROUND, false),
            colored = pref(SystemUiSettingsKeys.KEY_CC_PRIVACY_COLORED, true),
            names = pref(SystemUiSettingsKeys.KEY_CC_PRIVACY_NAMES, true),
            allApps = pref(SystemUiSettingsKeys.KEY_CC_PRIVACY_ALL_APPS, true),
            arrow = pref(SystemUiSettingsKeys.KEY_CC_PRIVACY_ARROW, true),
            dot = pref(SystemUiSettingsKeys.KEY_CC_PRIVACY_DOT, false),
            iconSize = pref(SystemUiSettingsKeys.KEY_CC_PRIVACY_ICON_SIZE, ControlCenterPrivacyPolicy.DEFAULT_ICON_SIZE),
            textSize = pref(SystemUiSettingsKeys.KEY_CC_PRIVACY_TEXT_SIZE, ControlCenterPrivacyPolicy.DEFAULT_TEXT_SIZE),
            offset = pref(SystemUiSettingsKeys.KEY_CC_PRIVACY_OFFSET, ControlCenterPrivacyPolicy.DEFAULT_OFFSET),
            onChange = { key, value -> changed(key, value) }
        )
    }
}

@Composable
private fun TunerSwitch(
    checked: Boolean,
    title: String,
    summary: String,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    SwitchPreference(
        checked = checked,
        onCheckedChange = onChange,
        title = title,
        summary = summary,
        enabled = enabled
    )
}

@Composable
private fun TunerSwitch(
    checked: Boolean,
    title: String,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    SwitchPreference(
        checked = checked,
        onCheckedChange = onChange,
        title = title,
        enabled = enabled
    )
}

@Composable
private fun PrivacyHeaderSection(
    enabled: Boolean, centered: Boolean, background: Boolean, colored: Boolean,
    names: Boolean, allApps: Boolean, arrow: Boolean, dot: Boolean,
    iconSize: Int, textSize: Int, offset: Int, onChange: (String, Any) -> Unit
) {
    AppSection(title = stringResource(R.string.icon_cc_privacy_title)) {
        TunerSwitch(enabled, stringResource(R.string.icon_cc_privacy_enabled),
            stringResource(R.string.icon_cc_privacy_enabled_summary)) {
            onChange(SystemUiSettingsKeys.KEY_CC_PRIVACY_ENABLED, it)
        }
        MiuixExpandableContent(visible = enabled) {
            ArrowPreference(
                title = stringResource(R.string.icon_cc_privacy_reset),
                summary = stringResource(R.string.icon_cc_privacy_reset_summary),
                onClick = {
                    listOf<Pair<String, Any>>(
                        SystemUiSettingsKeys.KEY_CC_PRIVACY_CENTER to true,
                        SystemUiSettingsKeys.KEY_CC_PRIVACY_BACKGROUND to false,
                        SystemUiSettingsKeys.KEY_CC_PRIVACY_COLORED to true,
                        SystemUiSettingsKeys.KEY_CC_PRIVACY_NAMES to true,
                        SystemUiSettingsKeys.KEY_CC_PRIVACY_ALL_APPS to true,
                        SystemUiSettingsKeys.KEY_CC_PRIVACY_ARROW to true,
                        SystemUiSettingsKeys.KEY_CC_PRIVACY_DOT to false,
                        SystemUiSettingsKeys.KEY_CC_PRIVACY_ICON_SIZE to ControlCenterPrivacyPolicy.DEFAULT_ICON_SIZE,
                        SystemUiSettingsKeys.KEY_CC_PRIVACY_TEXT_SIZE to ControlCenterPrivacyPolicy.DEFAULT_TEXT_SIZE,
                        SystemUiSettingsKeys.KEY_CC_PRIVACY_OFFSET to ControlCenterPrivacyPolicy.DEFAULT_OFFSET
                    ).forEach { (key, value) -> onChange(key, value) }
                }
            )
            TunerSwitch(centered, stringResource(R.string.icon_cc_privacy_center)) {
                onChange(SystemUiSettingsKeys.KEY_CC_PRIVACY_CENTER, it)
            }
            TunerSwitch(background, stringResource(R.string.icon_cc_privacy_background)) {
                onChange(SystemUiSettingsKeys.KEY_CC_PRIVACY_BACKGROUND, it)
            }
            TunerSwitch(colored, stringResource(R.string.icon_cc_privacy_colored)) {
                onChange(SystemUiSettingsKeys.KEY_CC_PRIVACY_COLORED, it)
            }
            TunerSwitch(names, stringResource(R.string.icon_cc_privacy_names)) {
                onChange(SystemUiSettingsKeys.KEY_CC_PRIVACY_NAMES, it)
            }
            TunerSwitch(allApps, stringResource(R.string.icon_cc_privacy_all_apps), enabled = names) {
                onChange(SystemUiSettingsKeys.KEY_CC_PRIVACY_ALL_APPS, it)
            }
            TunerSwitch(arrow, stringResource(R.string.icon_cc_privacy_arrow)) {
                onChange(SystemUiSettingsKeys.KEY_CC_PRIVACY_ARROW, it)
            }
            TunerSwitch(dot, stringResource(R.string.icon_cc_privacy_dot)) {
                onChange(SystemUiSettingsKeys.KEY_CC_PRIVACY_DOT, it)
            }
            PrivacySizeRow(R.string.icon_cc_privacy_icon_size, iconSize, 16..32, "dp") {
                onChange(SystemUiSettingsKeys.KEY_CC_PRIVACY_ICON_SIZE, it)
            }
            PrivacySizeRow(R.string.icon_cc_privacy_text_size, textSize, 9..20, "sp") {
                onChange(SystemUiSettingsKeys.KEY_CC_PRIVACY_TEXT_SIZE, it)
            }
            PrivacySizeRow(R.string.icon_cc_privacy_offset, offset, -16..24, "dp") {
                onChange(SystemUiSettingsKeys.KEY_CC_PRIVACY_OFFSET, it)
            }
        }
    }
}

@Composable
private fun PrivacySizeRow(@StringRes title: Int, value: Int, range: IntRange, unit: String, onChange: (Int) -> Unit) {
    val slider = rememberSliderEdit(value.coerceIn(range).toFloat())
    val sliderValue = slider.value
    var showDialog by rememberSaveable { mutableStateOf(false) }
    ArrowPreference(
        title = stringResource(title),
        endActions = { Text("${sliderValue.roundToInt()} $unit", color = MiuixTheme.colorScheme.onSurfaceVariantActions) },
        onClick = { showDialog = true },
        bottomAction = {
            Slider(
                value = sliderValue.coerceIn(range.first.toFloat(), range.last.toFloat()),
                onValueChange = slider::update,
                onValueChangeFinished = {
                    slider.finish { it.roundToInt().coerceIn(range).toFloat() }?.let { onChange(it.toInt()) }
                },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                steps = 0,
                showKeyPoints = false
            )
        }
    )
    IntValueDialog(
        show = showDialog,
        title = stringResource(title),
        summary = stringResource(R.string.privacy_value_range, range.first, range.last, unit),
        suffix = unit,
        range = range,
        currentValue = { sliderValue.roundToInt() },
        emptyValue = value,
        onValueConfirmed = { slider.sync(it.toFloat()); onChange(it) },
        onDismissRequest = { showDialog = false }
    )
}
