package com.takekazex.hypertweak.presentation.controlcenter

import kotlin.math.ceil
import kotlin.math.min

/**
 * Control-center element geometry shared by the corner-radius page's slider limits and preview.
 *
 * Values are the plugin's `values-sw340dp` dimens (the bucket every supported phone resolves):
 * `control_center_universal_1_row_size` 71.5dp, `control_center_universal_margin` 7dp on each
 * side (14dp between cells, so `2_rows_size` = 157dp and `4_rows_size` = 328dp),
 * `qs_tile_item_icon_size` 68dp and `control_center_universal_corner_radius` 24dp. Smaller
 * buckets only shrink these, so limits derived here never cut off a reachable radius.
 *
 * A rounded rectangle stops changing once its radius reaches half its short side, so that is
 * the largest radius worth offering for an element.
 */
object ControlCenterGeometry {
    const val CELL_DP = 71.5f
    const val GAP_DP = 14f
    const val TILE_ICON_DP = 68f
    const val STOCK_RADIUS_DP = 24f
    const val COLUMNS = 4

    /** Columns × rows, the same `CxR` token the resize page stores. */
    data class Span(val cols: Int, val rows: Int)

    val STOCK_CARD = Span(2, 1)
    val STOCK_SLIDER = Span(1, 2)
    val STOCK_MEDIA = Span(2, 2)
    val STOCK_DEVICE = Span(4, 1)

    /** Parses `CxR` exactly like the resize hook; null when blank or malformed. */
    fun parseSpan(raw: String?): Span? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.trim().lowercase().split("x")
        if (parts.size != 2) return null
        val cols = parts[0].trim().toIntOrNull() ?: return null
        val rows = parts[1].trim().toIntOrNull() ?: return null
        if (cols !in 1..COLUMNS || rows !in 1..4) return null
        return Span(cols, rows)
    }

    /** Length in dp of [cells] adjacent cells including the gaps between them. */
    fun extentDp(cells: Int): Float = cells * CELL_DP + (cells - 1) * GAP_DP

    /** Radius at which an element of [span] is a full capsule. */
    fun capsuleRadiusDp(span: Span): Float = extentDp(min(span.cols, span.rows)) / 2f

    /** Small tiles are circles at stock (`getCornerRadius() = tileSize / 2`). */
    const val TILE_CAPSULE_RADIUS_DP = TILE_ICON_DP / 2f

    /** Whole-dp slider limit that still reaches the capsule. */
    fun sliderLimitDp(capsuleRadiusDp: Float): Int = ceil(capsuleRadiusDp).toInt()
}
