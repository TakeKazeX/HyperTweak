package com.takekazex.hypertweak.ui.page.systemui.controlcenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlin.math.roundToInt
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.presentation.controlcenter.ControlCenterGeometry
import com.takekazex.hypertweak.presentation.controlcenter.ControlCenterGeometry.Span
import com.takekazex.hypertweak.settings.contract.AppSettingsStore
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.components.dialog.IntValueDialog
import com.takekazex.hypertweak.ui.components.slider.SliderEditState
import com.takekazex.hypertweak.ui.components.slider.rememberSliderEdit
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Control Center corner-radius overrides (Settings → Experimental → 控制中心圆角).
 *
 * Observable row values are persisted through AppSettingsStore and dispatched live to SystemUI.
 *
 * Each row mirrors the interface-scale interaction from [AppearancePage]: tapping the row expands an
 * inline slider AND opens a numeric value dialog for precise entry. The slider position is the
 * real radius: the host's stock radius is a snap point, and landing on it stores 0 ("follow
 * system", which keeps tracking the host). The left end is 1 dp because a stored 0 already means
 * follow system to the hook. Each row's range ends where its element becomes a full capsule/circle (half its short
 * side, see [ControlCenterGeometry]); past that the host drawable cannot round any further, so a
 * larger range only produced dead travel. The limits follow the resize page's sizes when that
 * feature is on. Stored values above a limit are left as-is and shown clamped.
 *
 * The compact preview above the rows draws a stock-ordered control center with every element
 * at its live (in-drag) radius, and the rows follow the same top-to-bottom order.
 */
@Composable
fun ControlCenterCornerPage(onBack: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    var enabled by rememberStoredSetting(SystemUiSettingsKeys.KEY_CC_CORNER_ENABLED, settingsStore::putBoolean) { settingsStore.getBoolean(SystemUiSettingsKeys.KEY_CC_CORNER_ENABLED, false) }

    val layout = remember { readCornerLayout(settingsStore) }
    val limits = remember(layout) { CornerKind.entries.associateWith { layout.limitDp(it) } }

    // Committed values keyed by kind; the slider states below carry the in-drag value.
    val itemValues = remember {
        mutableStateMapOf<CornerKind, Float>().apply {
            CornerKind.entries.forEach { this[it] = settingsStore.getFloat(it.key, 0f) }
        }
    }
    val edits: Map<CornerKind, SliderEditState> =
        CornerKind.entries.associateWith { kind -> rememberSliderEdit(kind.displayDp(itemValues[kind] ?: 0f)) }
    var active by remember { mutableStateOf<CornerKind?>(null) }

    AppScrollPage(
        title = stringResource(R.string.tweaks_cc_corner_enabled_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.charging_back),
    ) {

        AppSection(title = stringResource(R.string.tweaks_cc_corner_enabled_title)) {
            SwitchPreference(
                checked = enabled,
                onCheckedChange = { checked ->
                    enabled = checked
                },
                title = stringResource(R.string.tweaks_cc_corner_enabled_title),
                summary = stringResource(R.string.tweaks_cc_corner_enabled_summary)
            )
        }

        // Compact so the rows below stay on screen while one is dragged.
        AppSection(title = stringResource(R.string.tweaks_cc_corner_preview_title)) {
            ControlCenterCornerPreview(
                layout = layout,
                // Mirrors the values even while the master switch is off, so a radius can be
                // tuned before it is applied.
                radiusDp = { kind -> edits.getValue(kind).value.coerceAtMost(limits.getValue(kind).toFloat()) },
                highlighted = active
            )
        }

        AppSection(title = stringResource(R.string.tweaks_cc_corner_values_title)) {
            CornerKind.entries.forEach { kind ->
                CornerRadiusRow(
                    kind = kind,
                    title = stringResource(kind.titleRes),
                    summary = stringResource(kind.summaryRes),
                    slider = edits.getValue(kind),
                    limitDp = limits.getValue(kind),
                    expanded = active == kind,
                    onExpandedChange = { expanded ->
                        active = if (expanded) kind else active.takeUnless { it == kind }
                    },
                    committedValue = { itemValues[kind] ?: 0f },
                    onValueChange = { radiusDp ->
                        val stored = kind.storedDp(radiusDp)
                        itemValues[kind] = stored
                        settingsStore.putFloat(kind.key, stored)
                    }
                )
            }
        }
    }
}

/**
 * One corner-radius group: an expandable row whose inline Slider runs over 1..[limitDp] with the
 * host's stock radius as a snap point, and whose tap also opens a numeric dialog. [onValueChange]
 * receives the real radius in whole dp; the caller maps the stock radius to "follow system".
 */
@Composable
private fun CornerRadiusRow(
    kind: CornerKind,
    title: String,
    summary: String,
    slider: SliderEditState,
    limitDp: Int,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    committedValue: () -> Float,
    onValueChange: (Float) -> Unit
) {
    val limit = limitDp.toFloat()
    val stock = kind.stockRadiusDp
    ArrowPreference(
        title = title,
        summary = summary,
        endActions = {
            Text(
                text = cornerRadiusText(slider.value.coerceAtMost(limit), stock),
                color = MiuixTheme.colorScheme.onSurfaceVariantActions
            )
        },
        onClick = { onExpandedChange(!expanded) },
        holdDownState = expanded,
        bottomAction = {
            Slider(
                value = slider.value.coerceIn(MIN_RADIUS_DP, limit),
                onValueChange = slider::update,
                onValueChangeFinished = {
                    slider.finish { it.roundToInt().toFloat().coerceIn(MIN_RADIUS_DP, limit) }?.let(onValueChange)
                },
                valueRange = MIN_RADIUS_DP..limit,
                showKeyPoints = true,
                keyPoints = listOf(stock),
                magnetThreshold = 0.02f,
                // Ticks at the stock snap point and the ends only, never on every drag frame.
                hapticEffect = SliderDefaults.SliderHapticEffect.Step
            )
        }
    )
    // Tapping the row opens the numeric dialog at the same time the inline slider expands,
    // mirroring the interface-scale row in AppearancePage.
    IntValueDialog(
        show = expanded,
        title = stringResource(R.string.tweaks_cc_corner_dialog_title),
        summary = stringResource(R.string.tweaks_cc_corner_dialog_summary, stock.toInt(), limitDp),
        suffix = stringResource(R.string.tweaks_cc_corner_unit),
        range = MIN_RADIUS_DP.toInt()..limitDp,
        currentValue = { kind.displayDp(committedValue()).coerceAtMost(limit).toInt() },
        // An empty field goes back to the stock radius, i.e. follow system.
        emptyValue = stock.toInt(),
        onValueConfirmed = { onValueChange(it.toFloat()) },
        onDismissRequest = { onExpandedChange(false) }
    )
}

@Composable
private fun cornerRadiusText(value: Float, stock: Float): String {
    val dp = "${value.roundToInt()}${stringResource(R.string.tweaks_cc_corner_unit)}"
    return if (value.roundToInt() == stock.roundToInt()) {
        "${stringResource(R.string.tweaks_cc_corner_follow_system)} · $dp"
    } else {
        dp
    }
}

/** Left end of every slider; a stored 0 is reserved for "follow system". */
private const val MIN_RADIUS_DP = 1f

/** The five corner groups in the preview's top-to-bottom order, with each one's stock radius. */
internal enum class CornerKind(
    val titleRes: Int,
    val summaryRes: Int,
    val key: String,
    val stockRadiusDp: Float
) {
    CARD(R.string.tweaks_cc_corner_card_title, R.string.tweaks_cc_corner_card_summary, SystemUiSettingsKeys.KEY_CC_CORNER_CARD, ControlCenterGeometry.STOCK_RADIUS_DP),
    MEDIA(R.string.tweaks_cc_corner_media_title, R.string.tweaks_cc_corner_media_summary, SystemUiSettingsKeys.KEY_CC_CORNER_MEDIA, ControlCenterGeometry.STOCK_RADIUS_DP),
    SLIDER(R.string.tweaks_cc_corner_slider_title, R.string.tweaks_cc_corner_slider_summary, SystemUiSettingsKeys.KEY_CC_CORNER_SLIDER, ControlCenterGeometry.STOCK_RADIUS_DP),
    DEVICE(R.string.tweaks_cc_corner_device_title, R.string.tweaks_cc_corner_device_summary, SystemUiSettingsKeys.KEY_CC_CORNER_DEVICE, ControlCenterGeometry.STOCK_RADIUS_DP),
    // Small tiles are circles at stock: QSTileItemIconView.getCornerRadius() = tileSize / 2.
    TILE(R.string.tweaks_cc_corner_tile_title, R.string.tweaks_cc_corner_tile_summary, SystemUiSettingsKeys.KEY_CC_CORNER_TILE, ControlCenterGeometry.TILE_CAPSULE_RADIUS_DP);

    /** Slider position for a stored value: 0 ("follow system") sits on the stock radius. */
    fun displayDp(stored: Float): Float = if (stored <= 0f) stockRadiusDp else stored

    /** Stored value for a chosen radius: the stock radius is saved as "follow system". */
    fun storedDp(radiusDp: Float): Float = if (radiusDp.roundToInt() == stockRadiusDp.roundToInt()) 0f else radiusDp
}

/** Element sizes in effect: the resize page's sizes when it is on, otherwise stock. */
internal data class CornerLayout(
    val wifiCard: Span,
    val cellCard: Span,
    /** Every card size one corner key covers (stock cards plus any resized spec). */
    val allCards: List<Span>,
    val brightness: Span,
    val volume: Span,
    val media: Span,
    val device: Span
) {
    /**
     * Largest radius that still changes the element. Keys shared by several elements take the
     * largest one, so the biggest of them can still reach its capsule.
     */
    fun limitDp(kind: CornerKind): Int {
        val capsule = when (kind) {
            CornerKind.SLIDER -> maxOf(capsule(brightness), capsule(volume))
            CornerKind.TILE -> ControlCenterGeometry.TILE_CAPSULE_RADIUS_DP
            CornerKind.CARD -> allCards.maxOf(::capsule)
            CornerKind.DEVICE -> capsule(device)
            CornerKind.MEDIA -> capsule(media)
        }
        return ControlCenterGeometry.sliderLimitDp(capsule)
    }

    private fun capsule(span: Span) = ControlCenterGeometry.capsuleRadiusDp(span)
}

private fun readCornerLayout(store: AppSettingsStore): CornerLayout {
    val g = ControlCenterGeometry
    if (!store.getBoolean(SystemUiSettingsKeys.KEY_CC_RESIZE_ENABLED, false)) {
        return CornerLayout(g.STOCK_CARD, g.STOCK_CARD, listOf(g.STOCK_CARD), g.STOCK_SLIDER, g.STOCK_SLIDER, g.STOCK_MEDIA, g.STOCK_DEVICE)
    }
    // The same presets the resize hook applies, so the preview never shows a size it skips.
    fun span(size: ControlCenterSizes.Size) = Span(size.cols, size.rows)
    val cards = ControlCenterSizes.parseCardSizes(store.getString(SystemUiSettingsKeys.KEY_CC_CARD_SIZES, ""))
        .mapValues { (_, size) -> span(size) }
    fun token(key: String, element: ControlCenterSizes.Element, stock: Span) =
        ControlCenterSizes.resolve(element, store.getString(key, ""))?.let(::span) ?: stock
    return CornerLayout(
        wifiCard = cards["wifi"] ?: g.STOCK_CARD,
        cellCard = cards["cell"] ?: g.STOCK_CARD,
        allCards = listOf(g.STOCK_CARD) + cards.values,
        brightness = token(SystemUiSettingsKeys.KEY_CC_SIZE_BRIGHTNESS, ControlCenterSizes.Element.SLIDER, g.STOCK_SLIDER),
        volume = token(SystemUiSettingsKeys.KEY_CC_SIZE_VOLUME, ControlCenterSizes.Element.SLIDER, g.STOCK_SLIDER),
        media = token(SystemUiSettingsKeys.KEY_CC_SIZE_MEDIA, ControlCenterSizes.Element.MEDIA, g.STOCK_MEDIA),
        device = token(SystemUiSettingsKeys.KEY_CC_SIZE_DEVICE, ControlCenterSizes.Element.DEVICE, g.STOCK_DEVICE)
    )
}
