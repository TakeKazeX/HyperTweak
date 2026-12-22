package com.takekazex.hypertweak.ui.page.systemui.controlcenter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.byValue
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.AppSettingsStore
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes.Element
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes.Size
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.chrome.AppDropdownPreference
import com.takekazex.hypertweak.ui.chrome.AppOverlayDialog
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.AppTextButton
import com.takekazex.hypertweak.ui.chrome.AppTextField
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.NativeRootCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Control Center Sizes (Settings → Experimental → 控制中心尺寸).
 *
 * Every row reads its own key from [AppSettingsStore] and writes it back on change; the plugin
 * hook applies committed values live. Presets and the token format live in [ControlCenterSizes].
 * Labels spell out width × height in grid cells, the same order as the stored `CxR` token.
 */
@Composable
fun ControlCenterResizePage(onBack: () -> Unit) {
    val store = LocalAppSettingsStore.current
    var enabled by remember { mutableStateOf(store.getBoolean(SystemUiSettingsKeys.KEY_CC_RESIZE_ENABLED, false)) }

    AppScrollPage(
        title = stringResource(R.string.cc_resize_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.charging_back),
    ) {
        AppSection {
            SwitchPreference(
                checked = enabled,
                onCheckedChange = { checked ->
                    enabled = checked
                    store.putBoolean(SystemUiSettingsKeys.KEY_CC_RESIZE_ENABLED, checked)
                },
                title = stringResource(R.string.cc_resize_title),
                summary = stringResource(R.string.cc_resize_enabled_summary)
            )
            Note(stringResource(R.string.cc_size_row_note))
        }

        AppSection(title = stringResource(R.string.cc_size_section_cards)) {
            CardRow.entries.forEach { row ->
                CardSizeRow(store, row.spec, stringResource(row.titleRes), enabled)
            }
        }

        AppSection(title = stringResource(R.string.cc_size_section_sliders)) {
            TokenSizeRow(
                key = SystemUiSettingsKeys.KEY_CC_SIZE_BRIGHTNESS,
                element = Element.SLIDER,
                title = stringResource(R.string.cc_size_brightness),
                summary = stringResource(R.string.cc_size_brightness_summary),
                enabled = enabled,
            )
            TokenSizeRow(
                key = SystemUiSettingsKeys.KEY_CC_SIZE_VOLUME,
                element = Element.SLIDER,
                title = stringResource(R.string.cc_size_volume),
                summary = stringResource(R.string.cc_size_volume_summary),
                enabled = enabled,
            )
        }

        AppSection(title = stringResource(R.string.cc_size_section_other)) {
            TokenSizeRow(
                key = SystemUiSettingsKeys.KEY_CC_SIZE_MEDIA,
                element = Element.MEDIA,
                title = stringResource(R.string.cc_size_media),
                summary = stringResource(R.string.cc_size_media_summary),
                enabled = enabled,
            )
            TokenSizeRow(
                key = SystemUiSettingsKeys.KEY_CC_SIZE_DEVICE,
                element = Element.DEVICE,
                title = stringResource(R.string.cc_size_device),
                summary = stringResource(R.string.cc_size_device_summary),
                enabled = enabled,
            )
        }

        AppSection(title = stringResource(R.string.cc_tile_specs_section)) {
            Note(stringResource(R.string.cc_tile_specs_section_summary))
            // Rows appear once the list is read, so a slow root answer does not flash the fallback.
            rememberHostTiles()?.let { read ->
                val hostTiles = read.getOrNull()
                if (hostTiles == null) Note(stringResource(R.string.cc_tile_list_unavailable))
                tileRows(hostTiles).forEach { spec ->
                    TileSpecSwitch(store, spec, tileLabel(spec), enabled)
                }
                CustomTileSpecRow(store, enabled, hostTiles)
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
        style = MiuixTheme.textStyles.footnote1,
    )
}

// ─── Size rows ───────────────────────────────────────────────────────────────

internal enum class CardRow(val spec: String, val titleRes: Int) {
    WIFI("wifi", R.string.cc_size_card_wifi),
    CELL("cell", R.string.cc_size_card_cell),
    BT("bt", R.string.cc_size_card_bt),
    VOWIFI1("vowifi1", R.string.cc_size_card_vowifi1),
    VOWIFI2("vowifi2", R.string.cc_size_card_vowifi2),
}

/** Dropdown entries: "follow system" first, then the element's presets. */
@Composable
private fun sizeLabels(element: Element): List<String> = buildList {
    add(stringResource(R.string.cc_size_follow_system))
    element.presets.forEach { size ->
        val base = stringResource(R.string.cc_size_option, size.cols, size.rows)
        add(if (size == element.stock) stringResource(R.string.cc_size_default_label, base) else base)
    }
}

private fun indexOf(element: Element, size: Size?): Int =
    size?.let { element.presets.indexOf(it) + 1 }?.takeIf { it > 0 } ?: 0

private fun sizeAt(element: Element, index: Int): Size? = element.presets.getOrNull(index - 1)

@Composable
private fun CardSizeRow(store: AppSettingsStore, spec: String, title: String, enabled: Boolean) {
    var selected by remember(spec) {
        mutableStateOf(ControlCenterSizes.parseCardSizes(store.getString(SystemUiSettingsKeys.KEY_CC_CARD_SIZES, ""))[spec])
    }
    AppDropdownPreference(
        items = sizeLabels(Element.CARD),
        selectedIndex = indexOf(Element.CARD, selected),
        title = title,
        summary = stringResource(R.string.cc_size_card_summary),
        enabled = enabled,
        onSelectedIndexChange = { index ->
            val size = sizeAt(Element.CARD, index)
            selected = size
            // Read the stored map again so rows never overwrite each other's entries.
            val raw = store.getString(SystemUiSettingsKeys.KEY_CC_CARD_SIZES, "")
            store.putString(SystemUiSettingsKeys.KEY_CC_CARD_SIZES, ControlCenterSizes.withCardSize(raw, spec, size))
        }
    )
}

@Composable
private fun TokenSizeRow(key: String, element: Element, title: String, summary: String, enabled: Boolean) {
    val store = LocalAppSettingsStore.current
    var selected by remember(key) { mutableStateOf(ControlCenterSizes.resolve(element, store.getString(key, ""))) }
    AppDropdownPreference(
        items = sizeLabels(element),
        selectedIndex = indexOf(element, selected),
        title = title,
        summary = summary,
        enabled = enabled,
        onSelectedIndexChange = { index ->
            val size = sizeAt(element, index)
            selected = size
            store.putString(key, size?.token.orEmpty())
        }
    )
}

// ─── Quick switches as cards ─────────────────────────────────────────────────

private const val TAG = "ControlCenterResizePage"

private enum class KnownTileSpec(val spec: String, val titleRes: Int) {
    FLASHLIGHT("flashlight", R.string.cc_tile_flashlight),
    MUTE("mute", R.string.cc_tile_mute),
    AIRPLANE("airplane", R.string.cc_tile_airplane),
    ROTATION("rotation", R.string.cc_tile_rotation),
    BATTERY_SAVER("batterysaver", R.string.cc_tile_batterysaver),
    NIGHT("night", R.string.cc_tile_night),
    HOTSPOT("hotspot", R.string.cc_tile_hotspot),
    SCREENCAST("screencast", R.string.cc_tile_screencast),
    PAPER_MODE("papermode", R.string.cc_tile_papermode),
    QUIET_MODE("quietmode", R.string.cc_tile_quietmode),
    AUTO_BRIGHTNESS("autobrightness", R.string.cc_tile_autobrightness),
    COOLING_FAN("coolingfan", R.string.cc_tile_coolingfan),
}

private val knownLabels = KnownTileSpec.entries.associate { it.spec to it.titleRes }

private fun readSpecs(store: AppSettingsStore): Set<String> =
    ControlCenterSizes.parseSpecs(store.getString(SystemUiSettingsKeys.KEY_CC_TILE_CARD_SPECS, ""))

/**
 * The host's added quick switches, refreshed while the page is shown. Null until the first read;
 * a failed result when the list cannot be read, in which case the page falls back to the built-in
 * list. The setting is readable only to apps targeting SDK 33 or lower, so the read goes through
 * root (`settings get`); the change notification itself reaches every app.
 */
@Composable
private fun rememberHostTiles(): Result<List<String>>? {
    val context = LocalContext.current
    var tiles by remember { mutableStateOf<Result<List<String>>?>(null) }
    var generation by remember { mutableIntStateOf(0) }
    LaunchedEffect(generation) {
        tiles = withContext(Dispatchers.IO) { readHostTiles(context) }
    }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                generation++
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(ControlCenterSizes.HOST_TILES_KEY), false, observer
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return tiles
}

private fun readHostTiles(context: Context): Result<List<String>> {
    val raw = try {
        Settings.Secure.getString(context.contentResolver, ControlCenterSizes.HOST_TILES_KEY)
    } catch (_: SecurityException) {
        try {
            NativeRootCommand.run("settings get secure ${ControlCenterSizes.HOST_TILES_KEY}", maxBytes = 16 * 1024)
                .decodeToString().trim().takeIf { it != "null" }
        } catch (e: Exception) {
            DebugLog.w(TAG, "quick switch list unreadable", e)
            return Result.failure(e)
        }
    }
    return Result.success(ControlCenterSizes.parseHostTiles(raw))
}

/** Rows with a switch: the host's quick switches, or the built-in list when they are unknown. */
private fun tileRows(hostTiles: List<String>?): List<String> =
    hostTiles ?: KnownTileSpec.entries.map { it.spec }

@Composable
private fun tileLabel(spec: String): String {
    knownLabels[spec.lowercase()]?.let { return stringResource(it) }
    val context = LocalContext.current
    return remember(spec) {
        ControlCenterSizes.customTileComponent(spec)?.let { flat ->
            ComponentName.unflattenFromString(flat)?.let { component ->
                try {
                    context.packageManager.getServiceInfo(component, 0).loadLabel(context.packageManager).toString()
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }
        } ?: spec
    }
}

@Composable
private fun TileSpecSwitch(store: AppSettingsStore, spec: String, title: String, enabled: Boolean) {
    val key = spec.lowercase()
    var checked by remember(key) { mutableStateOf(key in readSpecs(store)) }
    SwitchPreference(
        checked = checked,
        enabled = enabled,
        onCheckedChange = { value ->
            checked = value
            val specs = readSpecs(store).toMutableList()
            if (value) specs += key else specs -= key
            store.putString(SystemUiSettingsKeys.KEY_CC_TILE_CARD_SPECS, ControlCenterSizes.writeSpecs(specs))
        },
        title = title
    )
}

/** Hand-typed specs: every selected spec without a row, such as a switch removed from the panel. */
@Composable
private fun CustomTileSpecRow(store: AppSettingsStore, enabled: Boolean, hostTiles: List<String>?) {
    val listed = remember(hostTiles) { tileRows(hostTiles).map { it.lowercase() }.toSet() }
    var expanded by remember { mutableStateOf(false) }
    var customs by remember(listed) { mutableStateOf(readSpecs(store).filterNot { it in listed }) }
    ArrowPreference(
        title = stringResource(R.string.cc_tile_custom_title),
        summary = customs.joinToString(", ").ifEmpty { stringResource(R.string.cc_tile_custom_summary) },
        enabled = enabled,
        onClick = { expanded = true }
    )
    AppOverlayDialog(
        show = expanded,
        title = stringResource(R.string.cc_tile_custom_title),
        summary = stringResource(R.string.cc_tile_custom_dialog_summary),
        onDismissRequest = { expanded = false },
        content = {
            val input = remember(expanded) { TextFieldState(customs.joinToString(",")) }
            AppTextField(
                modifier = Modifier.padding(bottom = 16.dp),
                state = input,
                lineLimits = TextFieldLineLimits.SingleLine,
                inputTransformation = InputTransformation.byValue { _, proposed -> proposed.filterNot(Char::isWhitespace) },
            )
            Row(horizontalArrangement = Arrangement.SpaceBetween) {
                AppTextButton(
                    text = stringResource(R.string.scale_cancel),
                    onClick = { expanded = false },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(20.dp))
                AppTextButton(
                    text = stringResource(R.string.scale_ok),
                    onClick = {
                        // Keep the listed switches; the dialog owns only the hand-typed specs.
                        val kept = readSpecs(store).filter { it in listed }
                        val typed = ControlCenterSizes.parseSpecs(input.text.toString())
                        store.putString(
                            SystemUiSettingsKeys.KEY_CC_TILE_CARD_SPECS,
                            ControlCenterSizes.writeSpecs(kept + typed)
                        )
                        customs = typed.filterNot { it in listed }
                        expanded = false
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary()
                )
            }
        }
    )
}
