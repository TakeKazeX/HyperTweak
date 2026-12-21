package com.takekazex.hypertweak.ui.page.systemui.icon

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.presentation.icon.SignalGlyphs
import com.takekazex.hypertweak.settings.contract.IconConfig
import com.takekazex.hypertweak.settings.contract.IconSlotPolicy
import com.takekazex.hypertweak.settings.contract.SignalArtworkStyle
import com.takekazex.hypertweak.settings.contract.StackedSpacing
import com.takekazex.hypertweak.settings.contract.MobileTypeLabelStyle
import com.takekazex.hypertweak.presentation.icon.duo.DuoContent
import com.takekazex.hypertweak.presentation.icon.duo.DuoDrawable
import com.takekazex.hypertweak.presentation.icon.duo.DuoSizes
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Height of the previewed bar.
 *
 * The ROM's base `status_bar_height` is 24dp, which leaves only 2dp around a 20dp slot box and read
 * as the bar pressing down on its own icons. The mock keeps the ROM's 20dp slot and draws the pill
 * at the height a cutout-era phone's bar actually has, so the icon row sits in the bar the way it
 * does on the device.
 */
private const val BAR_HEIGHT_DP = 32f

/** ROM clock size (`status_bar_clock_size_new`), so the mock reads at the bar's own scale. */
private const val CLOCK_SP = 14f

/** ROM mobile type size; the preview shows the `5G` label the host draws beside the bars. */
private const val NETWORK_TYPE_SP = CLOCK_SP

/** How often the preview clock re-reads the system time. */
private const val CLOCK_REFRESH_MS = 30_000L

/**
 * Live mock of the home status bar shown above the tab row.
 *
 * Layout mirrors the host: the clock sits at the leading edge with the left-placed icons
 * immediately after it (SystemUI inserts the left container right after the clock), the indicator
 * icons are right-aligned against the pinned connectivity cluster, and the cluster itself never
 * scrolls off the trailing edge. Both icon regions scroll horizontally on their own, so a narrow
 * screen or a large font can never hide the clock or the battery.
 *
 * The pill is painted rather than clipped, so a Duo glyph larger than the bar keeps drawing outside
 * it - exactly what the module's own view does in the host row.
 */
@Composable
internal fun StatusBarPreview(model: StatusBarPreviewModel, config: IconConfig, duoSizes: DuoSizes = DuoSizes(), mirrorAirplane: Boolean = false) {
    val clock = rememberClockText()
    val leftScroll = rememberScrollState()
    val indicatorScroll = rememberScrollState()
    // Keep the indicators next to the pinned cluster visible; the user scrolls towards the clock
    // to reveal the rest, exactly like reading a real status bar.
    LaunchedEffect(indicatorScroll.maxValue) {
        indicatorScroll.scrollTo(indicatorScroll.maxValue)
    }
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .background(MiuixTheme.colorScheme.surfaceContainer, RoundedCornerShape(percent = 50))
            .heightIn(min = BAR_HEIGHT_DP.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
            Row(
                Modifier.align(Alignment.CenterStart).horizontalScroll(leftScroll),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = clock,
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = CLOCK_SP.sp,
                    modifier = Modifier.padding(end = 6.dp)
                )
                model.leftSlots.forEach { slot -> PreviewGlyph(slot, model, config, duoSizes, mirrorAirplane) }
            }
        }
        Box(Modifier.weight(1f)) {
            Row(
                Modifier.align(Alignment.CenterEnd).horizontalScroll(indicatorScroll),
                verticalAlignment = Alignment.CenterVertically
            ) {
                model.indicatorSlots.forEach { slot -> PreviewGlyph(slot, model, config, duoSizes, mirrorAirplane) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            model.coreSlots.forEach { slot ->
                if (slot == PREVIEW_NATIVE_TYPE_SLOT) {
                    if (!config.stackedRowTypeLabels) PreviewNetworkType(model)
                } else {
                    PreviewGlyph(slot, model, config, duoSizes, mirrorAirplane)
                }
            }
        }
    }
}

@Composable
private fun PreviewNetworkType(model: StatusBarPreviewModel) {
    val networkLabel = if (model.small5GaEnabled) {
        buildAnnotatedString {
            append("5G")
            withStyle(
                SpanStyle(
                    fontSize = (NETWORK_TYPE_SP * model.typography.scale * MobileTypeLabelStyle.SMALL_5GA_SUFFIX_SCALE).sp
                )
            ) { append("A") }
        }
    } else {
        buildAnnotatedString { append(stringResource(R.string.icon_preview_network_type)) }
    }
    Text(
        text = networkLabel,
        color = MiuixTheme.colorScheme.onSurface,
        fontSize = (NETWORK_TYPE_SP * model.typography.scale).sp,
        fontWeight = if (model.typography.enabled) androidx.compose.ui.text.font.FontWeight(model.typography.weight) else null,
        modifier = Modifier.padding(horizontal = 1.dp)
    )
}

@Composable
private fun PreviewGlyph(
    slot: String,
    model: StatusBarPreviewModel,
    config: IconConfig,
    duoSizes: DuoSizes,
    mirrorAirplane: Boolean
) {
    if (slot == PREVIEW_DUO_SLOT) {
        model.duoContent?.let { DuoPreviewGlyph(model.duoSizeDp, model.duoMarginStartDp, duoSizes, it, config) }
        return
    }
    if (slot == IconSlotPolicy.SLOT_STACKED_SIGNAL ||
        (config.hasStackedSignal && slot in listOf(SLOT_SINGLE_SIM1, SLOT_SINGLE_SIM2))) {
        val stacked = config.stacked
        val height = SLOT_HEIGHT_DP * StackedSpacing.size(stacked.sizePercent) / 100f
        val glyphs = remember(stacked) {
            SignalGlyphs(SignalArtworkStyle.fromStored(stacked.stackedSignalStyle), stacked.barGap * SLOT_HEIGHT_DP / height)
        }
        val levels = when (slot) {
            SLOT_SINGLE_SIM1 -> listOf(4)
            SLOT_SINGLE_SIM2 -> listOf(2)
            else -> listOf(4, 2)
        }
        val labels = if (config.stackedRowTypeLabels && model.showNetworkType && !config.cellular.hideCellularType)
            listOf("5G", "4G").take(levels.size) else null
        SignalPreviewGlyph(glyphs, levels, MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.graphicsLayer {
                translationY = StackedSpacing.verticalOffset(stacked.verticalOffset).dp.toPx()
            },
            heightDp = height,
            weight = stacked.stackedWeight, labels = labels, typography = model.typography, gap = stacked.typeGap / height)
        return
    }
    StatusBarSlotGlyph(
        iconRes = when (slot) {
            SLOT_SINGLE_SIM1 -> R.drawable.ic_stat_sys_single_sim1
            SLOT_SINGLE_SIM2 -> R.drawable.ic_stat_sys_single_sim2
            else -> IconSlotCatalog.of(slot)?.iconRes ?: IconSlotCatalog.fallbackIconRes()
        },
        tint = MiuixTheme.colorScheme.onSurface,
        modifier = Modifier.graphicsLayer { scaleX = if (slot == "airplane" && mirrorAirplane) -1f else 1f }
    )
}

/** Uses the production drawable, so the preview cannot drift from the real Duo artwork. */
@Composable
private fun DuoPreviewGlyph(duoSizeDp: Float, marginStartDp: Float, sizes: DuoSizes, content: DuoContent, config: IconConfig) {
    val context = LocalContext.current
    val drawable = remember(context) { DuoDrawable() }
    val style = SignalArtworkStyle.fromStored(config.stacked.stackedSignalStyle)
    val glyphs = remember(style) { SignalGlyphs.duo(style) }
    drawable.cellularSignalPicture = remember(glyphs, content, config.stacked.stackedWeight) {
        if (content.hasCellularSignal) glyphs.picture(content.cellularSignalLevels, config.stacked.stackedWeight) else null
    }
    drawable.cellularSignalSplit = glyphs.split
    drawable.showTopPercent = config.duo.duoTopPercent
    drawable.dualSignalDots = config.duo.duoDualDots
    drawable.dualCenterDots = config.duo.duoCellularDots
    drawable.mirrorAirplane = config.misc.mirrorAirplane
    drawable.small5GaEnabled = config.cellular.cellularTypeSmall5ga
    drawable.content = content
    drawable.sizes = sizes
    drawable.foreground = MiuixTheme.colorScheme.onSurface.toArgb()
    // Match DuoIconView: positive margin reserves space before the glyph; negative pulls it closer.
    Canvas(
        Modifier
            .size(duoSizeDp.dp)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val gap = marginStartDp.dp.roundToPx()
                val width = (placeable.width + gap).coerceAtLeast(1)
                layout(width, placeable.height) {
                    placeable.placeRelative(width - placeable.width, 0)
                }
            }
    ) {
        drawable.setBounds(0, 0, size.width.toInt(), size.height.toInt())
        drawIntoCanvas { drawable.draw(it.nativeCanvas) }
    }
}

@Composable
private fun rememberClockText(): String {
    val context = LocalContext.current
    var text by remember { mutableStateOf(readClock(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(CLOCK_REFRESH_MS)
            text = readClock(context)
        }
    }
    return text
}

/** Respects the device's 12/24-hour setting, matching the host status bar. */
private fun readClock(context: Context): String =
    DateFormat.getTimeFormat(context).format(java.util.Date())
