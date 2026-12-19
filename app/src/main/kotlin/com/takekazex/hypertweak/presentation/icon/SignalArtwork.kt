package com.takekazex.hypertweak.presentation.icon

import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Picture
import android.graphics.RectF
import androidx.core.graphics.PathParser
import java.util.LinkedHashMap

/**
 * Generated signal bars on a [width] x [height] canvas: [rows] holds each row's four bar contours
 * (level 1..4) as path data, upper row first. Every contour has the topology
 * `M CCC H CCC V CCC H CCC V Z`, which `DuoSignalBars` requires to morph dots into bars.
 *
 * Instances are immutable. They also own bounded caches of their recordings and bitmaps, so a
 * caller that keeps one artwork reuses its pictures.
 */
class SignalArtwork internal constructor(
    val width: Float,
    val height: Float,
    val rows: List<List<String>>,
    val bounds: List<RowBounds>
) {
    data class RowBounds(val left: Float, val top: Float, val right: Float, val bottom: Float)

    val splitFraction: Float get() = (bounds[0].bottom + bounds[1].top) / (2f * height)

    init {
        require(width > 0f && height > 0f && width.isFinite() && height.isFinite())
        require(rows.size in 1..2 && rows.all { it.size == 4 })
    }

    val viewBox: RectF get() = RectF(0f, 0f, width, height)

    /** A new mutable contour of the bar at [row] and [level] (1..4). */
    fun path(row: Int, level: Int): Path = PathParser.createPathFromPathData(rows[row][level - 1])

    internal val bitmaps = ByteBudgetCache<String, Bitmap>(MAX_CACHED, 4L * 1024 * 1024) {
        it.allocationByteCount.toLong()
    }
    internal val pictures = object : LinkedHashMap<String, Picture>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Picture>?): Boolean =
            size > MAX_CACHED
    }

    private companion object {
        const val MAX_CACHED = 48
    }
}
