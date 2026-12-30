package com.takekazex.hypertweak.ui.page.systemui.icon

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.presentation.icon.NetworkSpeedArrowDrawable
import com.takekazex.hypertweak.presentation.icon.NetworkSpeedText
import com.takekazex.hypertweak.settings.contract.IconSettingsKeys
import com.takekazex.hypertweak.settings.contract.IconSlotPolicy
import com.takekazex.hypertweak.settings.contract.NetworkSpeedArrow
import com.takekazex.hypertweak.settings.contract.NetworkSpeedContent
import com.takekazex.hypertweak.settings.contract.NetworkSpeedLayout
import com.takekazex.hypertweak.settings.contract.NetworkSpeedOptions
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.chrome.AppDropdownPreference as OverlayDropdownPreference
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.components.MiuixExpandableContent
import com.takekazex.hypertweak.ui.components.dialog.IntValueDialog
import com.takekazex.hypertweak.ui.components.slider.rememberSliderEdit
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 实时网速: where the host's connection-speed icon is, how it looks and how often it samples. */
@Composable
internal fun NetworkSpeedSection(
    options: NetworkSpeedOptions,
    slotMode: Int,
    slotModes: List<String>,
    leftPlacementEnabled: Boolean,
    leftSelected: Boolean,
    onChange: (String, Any) -> Unit
) {
    val settingsStore = LocalAppSettingsStore.current
    AppSection(title = stringResource(R.string.icon_net_speed_title)) {
        NetworkSpeedPreview(options)
        OverlayDropdownPreference(
            title = stringResource(R.string.icon_rotation_lock_visibility),
            items = slotModes,
            selectedIndex = slotMode.coerceIn(0, slotModes.lastIndex),
            onSelectedIndexChange = {
                onChange(settingsStore.systemUi.slotKey(IconSlotPolicy.SLOT_NETWORK_SPEED), it)
            }
        )
        MiuixExpandableContent(visible = leftPlacementEnabled) {
            TunerSwitch(
                leftSelected,
                stringResource(R.string.icon_left_container_title)
            ) { onChange(IconSettingsKeys.KEY_ICON_LEFT_NETWORK_SPEED, it) }
        }
        OverlayDropdownPreference(
            title = stringResource(R.string.icon_net_speed_layout),
            items = listOf(
                stringResource(R.string.icon_net_speed_layout_system),
                stringResource(R.string.icon_net_speed_layout_single_row),
                stringResource(R.string.icon_net_speed_layout_dual_row)
            ),
            selectedIndex = options.layout.ordinal,
            onSelectedIndexChange = { onChange(IconSettingsKeys.KEY_ICON_NET_SPEED_LAYOUT, it) }
        )
        MiuixExpandableContent(visible = !options.dualRow) {
            OverlayDropdownPreference(
                title = stringResource(R.string.icon_net_speed_content),
                items = listOf(
                    stringResource(R.string.icon_net_speed_content_total),
                    stringResource(R.string.icon_net_speed_content_download),
                    stringResource(R.string.icon_net_speed_content_upload)
                ),
                selectedIndex = options.content.ordinal,
                onSelectedIndexChange = { onChange(IconSettingsKeys.KEY_ICON_NET_SPEED_CONTENT, it) }
            )
        }
        MiuixExpandableContent(visible = options.restyles) {
            SliderRow(
                stringResource(R.string.icon_net_speed_text_size),
                options.textSizePercent.toFloat(),
                NetworkSpeedOptions.TEXT_SIZE_RANGE_PERCENT.first.toFloat(),
                NetworkSpeedOptions.TEXT_SIZE_RANGE_PERCENT.last.toFloat(),
                normalize = { it.roundToInt().toFloat() },
                valueLabel = { "${it.roundToInt()}%" },
                keyPoints = listOf(NetworkSpeedOptions.DEFAULT_TEXT_SIZE_PERCENT.toFloat())
            ) { onChange(IconSettingsKeys.KEY_ICON_NET_SPEED_TEXT_SIZE, it.roundToInt()) }
            SliderRow(
                stringResource(R.string.icon_net_speed_weight),
                options.weight.toFloat(),
                NetworkSpeedOptions.WEIGHT_RANGE.first.toFloat(),
                NetworkSpeedOptions.WEIGHT_RANGE.last.toFloat(),
                normalize = { it.roundToInt().toFloat() },
                valueLabel = { it.roundToInt().toString() },
                keyPoints = listOf(NetworkSpeedOptions.DEFAULT_WEIGHT.toFloat())
            ) { onChange(IconSettingsKeys.KEY_ICON_NET_SPEED_WEIGHT, it.roundToInt()) }
        }
        MiuixExpandableContent(visible = options.dualRow) {
            SliderRow(
                stringResource(R.string.icon_net_speed_row_spacing),
                options.rowSpacingPercent.toFloat(),
                NetworkSpeedOptions.ROW_SPACING_RANGE_PERCENT.first.toFloat(),
                NetworkSpeedOptions.ROW_SPACING_RANGE_PERCENT.last.toFloat(),
                normalize = { it.roundToInt().toFloat() },
                valueLabel = { "${it.roundToInt()}%" },
                keyPoints = listOf(NetworkSpeedOptions.DEFAULT_ROW_SPACING_PERCENT.toFloat())
            ) { onChange(IconSettingsKeys.KEY_ICON_NET_SPEED_ROW_SPACING, it.roundToInt()) }
        }
        MiuixExpandableContent(visible = options.hasArrow) {
            val labels = listOf(
                stringResource(R.string.icon_net_speed_arrow_line),
                stringResource(R.string.icon_net_speed_arrow_triangle),
                stringResource(R.string.icon_net_speed_arrow_idle_outline),
                stringResource(R.string.icon_net_speed_arrow_chevron),
                stringResource(R.string.icon_net_speed_arrow_none)
            )
            OverlayDropdownPreference(
                title = stringResource(R.string.icon_net_speed_arrow),
                entry = DropdownEntry(
                    items = NetworkSpeedArrow.entries.map { arrow ->
                        DropdownItem(
                            text = labels[arrow.ordinal],
                            selected = arrow == options.arrow,
                            onClick = { onChange(IconSettingsKeys.KEY_ICON_NET_SPEED_ARROW, arrow.ordinal) },
                            icon = { modifier -> ArrowSample(arrow, options.weight, modifier) }
                        )
                    }
                )
            )
        }
        OverlayDropdownPreference(
            title = stringResource(R.string.icon_net_speed_precision),
            items = listOf(
                stringResource(R.string.icon_net_speed_precision_system),
                stringResource(R.string.icon_net_speed_precision_one_decimal),
                stringResource(R.string.icon_net_speed_precision_integer)
            ),
            selectedIndex = options.precision.ordinal,
            onSelectedIndexChange = { onChange(IconSettingsKeys.KEY_ICON_NET_SPEED_PRECISION, it) }
        )
        OverlayDropdownPreference(
            title = stringResource(R.string.icon_net_speed_unit),
            items = listOf(
                stringResource(R.string.icon_net_speed_unit_bytes_per_second),
                stringResource(R.string.icon_net_speed_unit_bytes),
                stringResource(R.string.icon_net_speed_unit_prefix),
                stringResource(R.string.icon_net_speed_unit_prefix_per_second)
            ),
            selectedIndex = options.unit.ordinal,
            onSelectedIndexChange = { onChange(IconSettingsKeys.KEY_ICON_NET_SPEED_UNIT, it) }
        )
        OverlayDropdownPreference(
            title = stringResource(R.string.icon_net_speed_interval),
            summary = stringResource(R.string.icon_net_speed_interval_summary),
            items = listOf(
                stringResource(R.string.icon_net_speed_interval_system),
                stringResource(R.string.icon_net_speed_interval_1s),
                stringResource(R.string.icon_net_speed_interval_2s),
                stringResource(R.string.icon_net_speed_interval_3s)
            ),
            selectedIndex = options.intervalSeconds,
            onSelectedIndexChange = { onChange(IconSettingsKeys.KEY_ICON_NET_SPEED_INTERVAL, it) }
        )
        TunerSwitch(
            options.hideSlow,
            stringResource(R.string.icon_net_speed_hide_slow),
            stringResource(R.string.icon_net_speed_hide_slow_summary)
        ) { onChange(IconSettingsKeys.KEY_ICON_NET_SPEED_HIDE_SLOW, it) }
        MiuixExpandableContent(visible = options.hideSlow) {
            SlowThresholdRow(options.slowThresholdKb) {
                onChange(IconSettingsKeys.KEY_ICON_NET_SPEED_SLOW_THRESHOLD, it)
            }
        }
    }
}

@Composable
private fun SlowThresholdRow(threshold: Int, onValueChange: (Int) -> Unit) {
    val range = NetworkSpeedOptions.THRESHOLD_RANGE_KB
    val slider = rememberSliderEdit(threshold.toFloat())
    var editing by remember { mutableStateOf(false) }
    ArrowPreference(
        title = stringResource(R.string.icon_net_speed_threshold),
        summary = stringResource(R.string.icon_net_speed_threshold_range),
        endActions = {
            Text("${slider.value.roundToInt()} KB/s", color = MiuixTheme.colorScheme.onSurfaceVariantActions)
        },
        onClick = { editing = !editing },
        holdDownState = editing,
        bottomAction = {
            Slider(
                value = slider.value.coerceIn(range.first.toFloat(), range.last.toFloat()),
                onValueChange = slider::update,
                onValueChangeFinished = { slider.finish { it.roundToInt().toFloat() }?.let { onValueChange(it.toInt()) } },
                valueRange = range.first.toFloat()..range.last.toFloat()
            )
        }
    )
    IntValueDialog(
        show = editing,
        title = stringResource(R.string.icon_net_speed_threshold),
        summary = stringResource(R.string.icon_net_speed_threshold_range),
        suffix = "KB/s",
        range = range,
        currentValue = { threshold },
        emptyValue = threshold,
        onValueConfirmed = onValueChange,
        onDismissRequest = { editing = false }
    )
}

/** An enlarged sample drawn with the production text format and arrows. */
@Composable
private fun NetworkSpeedPreview(options: NetworkSpeedOptions) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val textSize = (PREVIEW_SP * options.textScale).sp
        val speed = NetworkSpeedText.of(PREVIEW_BYTES, options)
        when (options.layout) {
            NetworkSpeedLayout.DUAL_ROW -> {
                // Shifted from a common center, like the host's two texts.
                val shift = with(LocalDensity.current) { textSize.toDp() } * (ROW_SHIFT * options.rowSpacingPercent / 100f)
                Box(Modifier.padding(vertical = shift), contentAlignment = Alignment.CenterEnd) {
                    Box(Modifier.offset(y = -shift)) {
                        PreviewRow(NetworkSpeedText.of(0L, options), options.arrow, textSize, options.weight, up = true)
                    }
                    Box(Modifier.offset(y = shift)) {
                        PreviewRow(speed, options.arrow, textSize, options.weight, up = false)
                    }
                }
            }
            NetworkSpeedLayout.SINGLE_ROW -> PreviewRow(
                speed,
                if (options.hasArrow) options.arrow else NetworkSpeedArrow.NONE,
                textSize,
                options.weight,
                up = options.content == NetworkSpeedContent.UPLOAD
            )
            NetworkSpeedLayout.SYSTEM -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(speed.number, fontSize = PREVIEW_SP.sp)
                Text(speed.unit, fontSize = PREVIEW_SP.sp)
            }
        }
        Text(
            stringResource(R.string.icon_net_speed_hint),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun PreviewRow(speed: NetworkSpeedText, arrow: NetworkSpeedArrow, textSize: TextUnit, weight: Int, up: Boolean) {
    val density = LocalDensity.current
    val color = MiuixTheme.colorScheme.onSurface.toArgb()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        // Compose picks the nearest named weight; a Paint takes any axis value, like the status bar.
        val text = speed.number + speed.unit
        val paint = remember(textSize, weight, density, color) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                this.textSize = with(density) { textSize.toPx() }
                typeface = Typeface.create("mipro-bold", Typeface.NORMAL)
                fontFeatureSettings = "tnum"
                if (weight != NetworkSpeedOptions.DEFAULT_WEIGHT) fontVariationSettings = "'wght' $weight"
            }
        }
        val metrics = paint.fontMetrics
        val textBox = with(density) { DpSize(paint.measureText(text).toDp(), (metrics.descent - metrics.ascent).toDp()) }
        Canvas(Modifier.size(textBox).semantics { contentDescription = text }) {
            drawIntoCanvas { it.nativeCanvas.drawText(text, 0f, -metrics.ascent, paint) }
        }
        if (arrow != NetworkSpeedArrow.NONE) {
            ArrowGlyph(arrow, textSize, weight, up, speed.idle)
        }
    }
}

/** An idle upload beside an active download, so every style shows how it differs. */
@Composable
private fun ArrowSample(arrow: NetworkSpeedArrow, weight: Int, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        ArrowGlyph(arrow, PREVIEW_SP.sp, weight, up = true, idle = true)
        ArrowGlyph(arrow, PREVIEW_SP.sp, weight, up = false, idle = false)
    }
}

/** [NetworkSpeedArrow.NONE] draws nothing but keeps the size, so labels beside samples stay aligned. */
@Composable
private fun ArrowGlyph(arrow: NetworkSpeedArrow, textSize: TextUnit, weight: Int, up: Boolean, idle: Boolean) {
    val density = LocalDensity.current
    val color = MiuixTheme.colorScheme.onSurface.toArgb()
    val drawable = remember(arrow, textSize, weight, up, density, color, idle) {
        NetworkSpeedArrowDrawable(arrow, up, with(density) { textSize.toPx() }, weight, { color }, { idle })
    }
    val size = with(density) { DpSize(drawable.intrinsicWidth.toDp(), drawable.intrinsicHeight.toDp()) }
    Canvas(Modifier.size(size)) { drawIntoCanvas { drawable.draw(it.nativeCanvas) } }
}

/** The host shifts its 7 dp rows by 4.2 dp on average. */
private const val ROW_SHIFT = 0.6f
private const val PREVIEW_SP = 16
private const val PREVIEW_BYTES = 1_293_943L
