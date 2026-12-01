package com.takekazex.hypertweak.presentation.icon

import com.takekazex.hypertweak.settings.contract.SignalWeight

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.PorterDuff
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Rendering inputs that affect bitmap geometry or the white alpha mask. */
data class SignalRenderConfig(
    val iconHeightPx: Int,
    val scale: Float = 1f,
    val alphaFg: Float = 1f,
    val alphaBg: Float = 0.35f,
    val alphaError: Float = 0.7f,
    val densityDpi: Int = 0,
    val fontScale: Float = 1f,
    val signalWeight: Float = 0f
)

/**
 * White alpha-mask renderer for [SignalArtwork].
 *
 * A recording draws each bar with its level's opacity: lit bars at [SignalRenderConfig.alphaFg],
 * unlit ones at `alphaBg`, every bar at `alphaError` when the level is negative. Stacked bars
 * are expanded by a round-join stroke of [SignalWeight.strokeWidth]; the fill and its stroke
 * share one layer, so the overlap is not drawn twice. Recordings and bitmaps are cached on the
 * artwork; bitmaps are never recycled here because a host StatusBarIcon may still own one.
 */
object SignalArtworkRenderer {
    /** Picture units per artwork height. */
    private const val PICTURE_HEIGHT = 100

    fun signalPicture(artwork: SignalArtwork, levels: List<Int>, background: Float = .28f, error: Float = background,
                      weight: Float = 0f): Picture =
        picture(artwork, levels, SignalRenderConfig(20, alphaBg = background, alphaError = error, signalWeight = weight))

    /**
     * Rasterizes composed vector commands, such as bars with per-row labels, at the icon height.
     * Uncached: the caller publishes only when its own render key changes.
     */
    fun renderPicture(commands: Picture, config: SignalRenderConfig): Bitmap {
        val safe = config.safe()
        val contentHeight = max(1, ceil(safe.iconHeightPx * safe.scale).toInt())
        val contentWidth = max(1, ceil(contentHeight * commands.width.toFloat() / max(1, commands.height)).toInt())
        return createBitmap(contentWidth.coerceAtMost(2048), contentHeight, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).drawPicture(commands, RectF(0f, 0f, contentWidth.toFloat(), contentHeight.toFloat()))
        }
    }

    fun renderSingle(artwork: SignalArtwork, level: Int, config: SignalRenderConfig): Bitmap =
        render(artwork, listOf(level), config)

    fun renderStacked(artwork: SignalArtwork, upperLevel: Int, lowerLevel: Int, config: SignalRenderConfig): Bitmap =
        render(artwork, listOf(upperLevel, lowerLevel), config)

    private fun render(artwork: SignalArtwork, levels: List<Int>, config: SignalRenderConfig): Bitmap {
        val safe = config.safe()
        val contentHeight = max(1, ceil(safe.iconHeightPx * safe.scale).toInt())
        val contentWidth = max(1, ceil(contentHeight * artwork.width / artwork.height).toInt())
        val outputWidth = contentWidth.coerceAtMost(2048)
        val key = "$levels|$contentHeight|$contentWidth|${safe.alphaFg}|${safe.alphaBg}|${safe.alphaError}|" +
            "${safe.densityDpi}|${safe.fontScale}|${safe.signalWeight}"
        synchronized(artwork) { artwork.bitmaps[key]?.let { return it } }

        val bitmap = createBitmap(outputWidth, contentHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        // Both the bitmap bridge and Duo replay the same vector commands at their final size.
        canvas.drawPicture(picture(artwork, levels, safe), RectF(0f, 0f, contentWidth.toFloat(), contentHeight.toFloat()))
        synchronized(artwork) { artwork.bitmaps[key] = bitmap }
        return bitmap
    }

    private fun picture(artwork: SignalArtwork, levels: List<Int>, config: SignalRenderConfig): Picture {
        require(levels.size == artwork.rows.size) { "expected ${artwork.rows.size} levels, got ${levels.size}" }
        val safe = config.safe()
        val key = "$levels|${safe.alphaFg}|${safe.alphaBg}|${safe.alphaError}|${safe.signalWeight}"
        return synchronized(artwork) {
            artwork.pictures[key] ?: record(artwork, levels, safe).also { artwork.pictures[key] = it }
        }
    }

    private fun record(artwork: SignalArtwork, levels: List<Int>, config: SignalRenderConfig): Picture {
        val width = (PICTURE_HEIGHT * artwork.width / artwork.height).toInt().coerceAtLeast(1)
        // Fit the canvas into the recording, centred, preserving its aspect ratio.
        val scale = min(width / artwork.width, PICTURE_HEIGHT / artwork.height)
        val stroke = if (artwork.rows.size > 1) SignalWeight.strokeWidth(config.signalWeight) else 0f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeJoin = Paint.Join.ROUND
        }
        return Picture().apply {
            val canvas = beginRecording(width, PICTURE_HEIGHT)
            try {
                canvas.translate((width - artwork.width * scale) / 2f, (PICTURE_HEIGHT - artwork.height * scale) / 2f)
                canvas.scale(scale, scale)
                // Lower row first and level 4 first, the order of the measured artwork.
                for (row in artwork.rows.indices.reversed()) {
                    for (level in 4 downTo 1) {
                        val path = artwork.path(row, level)
                        val alpha = segmentAlpha(levels[row], level, config)
                        val layered = alpha < 255
                        if (layered) canvas.saveLayerAlpha(null, alpha)
                        canvas.drawPath(path, fill)
                        if (stroke > 0f) canvas.drawPath(path, outline)
                        if (layered) canvas.restore()
                    }
                }
            } finally {
                endRecording()
            }
        }
    }

    /** The 8-bit layer alpha of [segment]; the scale by 256 matches the reference artwork renderer. */
    private fun segmentAlpha(level: Int, segment: Int, config: SignalRenderConfig): Int {
        val opacity = when {
            level < 0 -> config.alphaError
            level.coerceIn(0, 4) >= segment -> config.alphaFg
            else -> config.alphaBg
        }
        return (opacity * 256f).toInt().coerceIn(0, 255)
    }

    private fun SignalRenderConfig.safe(): SignalRenderConfig = copy(
        iconHeightPx = iconHeightPx.coerceIn(1, 512),
        scale = scale.takeIf { it.isFinite() }?.coerceIn(0.1f, 4f) ?: 1f,
        alphaFg = alphaFg.safeAlpha(1f),
        alphaBg = alphaBg.safeAlpha(0.35f),
        alphaError = alphaError.safeAlpha(0.7f),
        signalWeight = SignalWeight.normalize(signalWeight),
        fontScale = fontScale.takeIf { it.isFinite() }?.coerceIn(0.1f, 4f) ?: 1f
    )

    private fun Float.safeAlpha(default: Float): Float = takeIf { isFinite() }?.coerceIn(0f, 1f) ?: default
}
