package com.takekazex.hypertweak.ui.page.systemui.controlcenter

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.presentation.controlcenter.ControlCenterGeometry
import com.takekazex.hypertweak.presentation.controlcenter.ControlCenterGeometry.Span
import com.takekazex.hypertweak.presentation.slider.SliderPercentageColors
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val PREVIEW_SLIDER_PERCENT = 0.6f
private const val TILE_ROWS_BELOW_DEVICE = 1

/** Grid width of the preview: small enough to leave the rows below it on screen. */
private val PREVIEW_GRID_WIDTH = 132.dp

/** Stock enabled-tile accent, used for one tile so the circle reads against the grey ones. */
private val TILE_ACTIVE = Color(0xFF277AF7)
private val PANEL_SURFACE = Color(0x26FFFFFF)

/**
 * A control center laid out in the host's stock order (big cards, media, brightness/volume,
 * device center, one row of quick tiles) at the sizes in [layout], packed first-fit into the
 * 4-column grid. Tiles only go below the device center, never into a gap above it. Each element is drawn at [radiusDp] for its [CornerKind]; the
 * shape clamps to half the short side exactly like the host drawable, so what the preview shows
 * at the slider's end is what the device shows. [highlighted] outlines the row being edited.
 */
@Composable
internal fun ControlCenterCornerPreview(
    layout: CornerLayout,
    radiusDp: (CornerKind) -> Float,
    highlighted: CornerKind?
) {
    val placed = remember(layout) { packPreview(layout) }
    val rows = placed.maxOf { it.row + it.span.rows }
    val g = ControlCenterGeometry
    val gridWidthDp = g.extentDp(g.COLUMNS)
    val gridHeightDp = g.extentDp(rows)
    val colors = MiuixTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
    BoxWithConstraints(
        Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF1C1C1E))
            .padding(12.dp).width(PREVIEW_GRID_WIDTH)
    ) {
        val scale = maxWidth.value / gridWidthDp
        fun dp(hostDp: Float): Dp = (hostDp * scale).dp
        Box(Modifier.fillMaxWidth().height(dp(gridHeightDp))) {
            placed.forEachIndexed { index, item ->
                val radius = dp(radiusDp(item.kind))
                val outline = if (item.kind == highlighted) colors.primary else Color.Transparent
                val x = dp(item.col * (g.CELL_DP + g.GAP_DP))
                val y = dp(item.row * (g.CELL_DP + g.GAP_DP))
                val w = dp(g.extentDp(item.span.cols))
                val h = dp(g.extentDp(item.span.rows))
                Box(Modifier.offset(x, y).size(w, h), contentAlignment = Alignment.Center) {
                    when (item.kind) {
                        CornerKind.TILE -> {
                            val shape = RoundedCornerShape(radius)
                            Box(
                                Modifier.size(dp(g.TILE_ICON_DP)).clip(shape)
                                    .background(if (index == firstTileIndex(placed)) TILE_ACTIVE else Color(SliderPercentageColors.CC_TRACK))
                                    .border(2.dp, outline, shape)
                            )
                        }
                        CornerKind.SLIDER -> {
                            // The hook rounds only the track; the fill keeps its own 2dp corners
                            // and is clipped by the track outline, which is what this draws.
                            val shape = RoundedCornerShape(radius)
                            Box(
                                Modifier.fillMaxSize().clip(shape).background(Color(SliderPercentageColors.CC_TRACK))
                                    .border(2.dp, outline, shape),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().fillMaxHeight(PREVIEW_SLIDER_PERCENT)
                                        .background(Color(SliderPercentageColors.CC_FILL))
                                )
                            }
                        }
                        CornerKind.CARD, CornerKind.DEVICE, CornerKind.MEDIA -> {
                            val shape = RoundedCornerShape(radius)
                            Box(
                                Modifier.fillMaxSize().clip(shape).background(PANEL_SURFACE)
                                    .border(2.dp, outline, shape),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                // An icon disc where the host puts one, so the shape reads as a card.
                                Box(
                                    Modifier.padding(start = dp(14f)).size(dp(36f)).clip(CircleShape)
                                        .background(if (item.kind == CornerKind.CARD) TILE_ACTIVE else Color(0x40FFFFFF))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

private data class PlacedElement(val kind: CornerKind, val span: Span, val col: Int, val row: Int)

private fun firstTileIndex(placed: List<PlacedElement>) = placed.indexOfFirst { it.kind == CornerKind.TILE }

/** First-fit packing into [ControlCenterGeometry.COLUMNS] columns, row-major. */
private fun packPreview(layout: CornerLayout): List<PlacedElement> {
    val tile = Span(1, 1)
    val order = buildList {
        add(CornerKind.CARD to layout.wifiCard)
        add(CornerKind.CARD to layout.cellCard)
        add(CornerKind.MEDIA to layout.media)
        add(CornerKind.SLIDER to layout.brightness)
        add(CornerKind.SLIDER to layout.volume)
        add(CornerKind.DEVICE to layout.device)
        repeat(ControlCenterGeometry.COLUMNS * TILE_ROWS_BELOW_DEVICE) { add(CornerKind.TILE to tile) }
    }
    val columns = ControlCenterGeometry.COLUMNS
    val occupied = mutableListOf<BooleanArray>()
    fun free(col: Int, row: Int, span: Span): Boolean {
        if (col + span.cols > columns) return false
        for (r in row until row + span.rows) {
            while (occupied.size <= r) occupied += BooleanArray(columns)
            for (c in col until col + span.cols) if (occupied[r][c]) return false
        }
        return true
    }
    var tilesFromRow = 0
    return order.map { (kind, span) ->
        var row = if (kind == CornerKind.TILE) tilesFromRow else 0
        var spot: Pair<Int, Int>? = null
        while (spot == null) {
            for (col in 0 until columns) if (free(col, row, span)) { spot = col to row; break }
            row++
        }
        val (col, r) = spot
        for (rr in r until r + span.rows) for (c in col until col + span.cols) occupied[rr][c] = true
        if (kind == CornerKind.DEVICE) tilesFromRow = r + span.rows
        PlacedElement(kind, span, col, r)
    }
}
