package com.takekazex.hypertweak.presentation.icon.duo

import android.content.Context
import android.graphics.Picture
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import com.takekazex.hypertweak.presentation.icon.applyTo
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import androidx.core.graphics.withSave
import com.takekazex.hypertweak.presentation.icon.NetworkLabel
import com.takekazex.hypertweak.presentation.icon.SignalGlyphs
import com.takekazex.hypertweak.presentation.icon.AirplaneGlyph
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Three-in-one glyph: a power ring, cellular/Wi-Fi state and the active SIM signal.
 *
 * Coordinates are authored in a 32-unit viewport and scaled uniformly into the bounds by the
 * smaller side, so the host's non-square battery slot cannot stretch the artwork.
 *
 * The compact cellular form uses a stacked or single signal in the ring and places its type in the
 * open bottom arc. Expanded Duo keeps the battery ring and original host battery glyph; native
 * network icons return to their expanded positions.
 *
 * Host foreground tint drives every layer; battery semantics stay on the charged part of the ring.
 */
enum class DuoRenderLayer { COMPOSITE, POWER_TRACK }

class DuoDrawable(context: Context, private val layer: DuoRenderLayer = DuoRenderLayer.COMPOSITE) : Drawable() {
    private val airplaneDrawable = if (layer == DuoRenderLayer.POWER_TRACK) null else AirplaneGlyph.loadGlyph(context)
    var showTopPercent = false
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    var topIndicatorsEnabled = true
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    /** Power handover keeps its arc but draws the moving header independently. */
    var hideTopIndicators = false
    var topGapProgress = 0f
    var topGapEndHalfDegrees: Float? = null
    /** Setting: two SIMs show eight centre dots instead of stacked bars. */
    var dualCenterDots = false
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    /** Centre dots in effect: a single SIM always keeps its bars. */
    val cellularDots: Boolean get() = dualCenterDots && (content?.cellularSignalLevels?.size ?: 0) > 1
    var dualSignalDots = false
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    var hiddenDotRows: Set<Int> = emptySet()
    var mirrorAirplane = false
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val headerRenderer = DuoTopRenderer(context)
    private val networkSuffixPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = BatteryRing()
    private val signalBounds = RectF()
    private val batteryBounds = Rect()
    private var defaultSignal: Pair<List<Int>, Picture>? = null
    private val signalPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var opacity = 255
    private var dotsKey: DotKey? = null
    private var dotsPicture: Picture? = null
    private var signalFilterColor = Int.MIN_VALUE
    private var signalColorFilter: PorterDuffColorFilter? = null

    var nativeWifi: Drawable? = null
        set(value) { if (field !== value) { field = value; invalidateSelf() } }

    var sizes = DuoSizes()
        set(value) { if (field != value) { field = value; invalidateSelf() } }

    var foreground: Int = Color.WHITE
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    var hidePowerTrack = false
    var hiddenSignalRows: Set<Int> = emptySet()
    var networkOnly = false
    var hideAirplane = false
    var hideNetwork = false
    /** Expanded SystemUI keeps a top bolt; independent AOD artwork retains its battery policy. */
    var chargingBoltOnTop = false
    var batteryOnly = false
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    var hideSignalDots = false
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    var small5GaEnabled = false
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    var content: DuoContent? = null
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    var cellularSignalPicture: Picture? = null
        set(value) { if (field !== value) { field = value; invalidateSelf() } }
    /** Height fraction between the two rows of [cellularSignalPicture]'s artwork family. */
    var cellularSignalSplit = DEFAULT_SIGNAL_SPLIT
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    var innerBatteryDrawable: Drawable? = null
        set(value) { if (field !== value) { field = value; invalidateSelf() } }

    override fun draw(canvas: Canvas) {
        val state = content ?: return
        if (bounds.isEmpty) return
        val side = min(bounds.width(), bounds.height()).toFloat()
        if (side <= 0f) return
        val cellular = !networkOnly && !batteryOnly && state.wifiLevel == null &&
            state.hasCellularSignal
        val compactRing = !networkOnly
        val top = if (!networkOnly && (!batteryOnly || chargingBoltOnTop && state.battery.charging) &&
            !hidePowerTrack && topIndicatorsEnabled)
            headerRenderer.measure(state.battery.percent, showTopPercent && !batteryOnly, state.battery.charging, sizes)
        else null
        val save = canvas.save()
        try {
            canvas.translate(
                bounds.left + (bounds.width() - side) / 2f,
                bounds.top + (bounds.height() - side) / 2f
            )
            canvas.scale(side / VIEWPORT, side / VIEWPORT)

            canvas.withSave {
                if (compactRing) {
                    translate(CENTER, COMPACT_RING_CENTER_Y)
                    scale(COMPACT_RING_SCALE, COMPACT_RING_SCALE)
                    translate(-CENTER, -CENTER)
                }
                if (!networkOnly && !hidePowerTrack) {
                    drawPowerTrack(this, state, top?.geometry)
                    if (top != null && !hideTopIndicators) headerRenderer.draw(this, top, foreground, opacity)
                }
                if (layer == DuoRenderLayer.POWER_TRACK) return@withSave
                if (batteryOnly) {
                    drawInnerBattery(this)
                } else if (state.airplaneMode && state.wifiLevel == null) {
                    if (networkOnly && !hideAirplane && !hideNetwork) drawAirplane(this)
                } else {
                    val wifi = state.wifiLevelToDraw
                    if (wifi != null && !hideNetwork) {
                        drawWifi(this, wifi)
                    } else if (cellular && !cellularDots) {
                        drawCellularSignal(this, state)
                    } else if (networkOnly && !hideNetwork && state.wifiLevel == null) {
                        drawNetworkLabel(this, state, CENTER)
                    }
                }
            }

            if (layer == DuoRenderLayer.POWER_TRACK) return
            if (cellular && cellularDots && !hideNetwork) drawSignalDots(canvas)
            if (state.airplaneMode && !batteryOnly && !networkOnly) {
                if (!hideAirplane) canvas.withSave {
                    translate(0f, LABEL_CENTER_Y - CENTER)
                    scale(.58f, .58f, CENTER, CENTER)
                    drawAirplane(this)
                }
            } else if (cellular && !hideNetwork && state.networkLabel != null) {
                drawNetworkLabel(canvas, state, LABEL_CENTER_Y)
            } else if (!batteryOnly && !networkOnly && state.wifiLevel != null) {
                if (!hideSignalDots) drawSignalDots(canvas)
            }
        } finally {
            canvas.restoreToCount(save)
        }
    }

    /** Reserve ring first, then the charged portion of the same arc on top. */
    private fun drawPowerTrack(canvas: Canvas, state: DuoContent, top: DuoTopGeometry.Header?) = canvas.withSave {
        scale(sizes.ring, sizes.ring, CENTER, CENTER)
        ring.draw(this, state.battery, top, foreground, opacity, topGapProgress, topGapEndHalfDegrees)
    }

    /** Header-only drawing in the authored viewport, for the finger-driven percentage path. */
    fun drawTopIndicators(canvas: Canvas, drawNumber: Boolean = true, drawBolt: Boolean = true) {
        val state = content ?: return
        val top = headerRenderer.measure(state.battery.percent, showTopPercent, state.battery.charging, sizes) ?: return
        canvas.withSave {
            translate(CENTER, COMPACT_RING_CENTER_Y)
            scale(COMPACT_RING_SCALE, COMPACT_RING_SCALE)
            translate(-CENTER, -CENTER)
            headerRenderer.draw(this, top, foreground, opacity, drawNumber, drawBolt)
        }
    }

    /** Number-only ink slot: the independently animated bolt must not shift its travel origin. */
    fun topNumberViewportBounds(out: RectF): Boolean {
        if (!showTopPercent) return false
        val state = content ?: return false
        val layout = headerRenderer.measure(state.battery.percent, showTopPercent, state.battery.charging, sizes)
            ?: return false
        val top = layout.geometry
        val cy = COMPACT_RING_CENTER_Y + (top.centerY - CENTER) * COMPACT_RING_SCALE
        val glyphScale = layout.glyphScale * top.scale * COMPACT_RING_SCALE
        val left = CENTER - top.width * COMPACT_RING_SCALE / 2f + layout.inkLeft * glyphScale
        val width = layout.inkWidth * glyphScale
        val halfHeight = top.height * COMPACT_RING_SCALE / 2f
        out.set(left, cy - halfHeight, left + width, cy + halfHeight)
        return true
    }

    /** Bolt positions share the header's ink geometry, including the optional number's width. */
    fun chargingBoltViewportBounds(out: RectF): Boolean {
        val state = content ?: return false
        if (!state.battery.charging) return false
        val top = headerRenderer.measure(state.battery.percent, showTopPercent && !batteryOnly, true, sizes)!!.geometry
        val scale = top.scale * COMPACT_RING_SCALE
        val cx = CENTER + (top.rawWidth / 2f - DuoTopGeometry.BOLT_WIDTH / 2f) * scale
        val cy = COMPACT_RING_CENTER_Y + (top.centerY - CENTER) * COMPACT_RING_SCALE
        out.set(cx - DuoTopGeometry.BOLT_WIDTH * scale / 2f, cy - DuoTopGeometry.BOLT_HEIGHT * scale / 2f,
            cx + DuoTopGeometry.BOLT_WIDTH * scale / 2f, cy + DuoTopGeometry.BOLT_HEIGHT * scale / 2f)
        return true
    }

    fun drawChargingBolt(canvas: Canvas) = headerRenderer.drawBolt(canvas, foreground, opacity)

    fun signalDotRows(): List<DuoSignalRow> {
        val state = content
        if (cellularDots && state != null && state.wifiLevel == null && !state.airplaneMode) {
            return state.cellularSignalRows.take(2).ifEmpty {
                state.cellularSignalLevels.take(2).mapIndexed { i, level -> DuoSignalRow(-1 - i, i, level) }
            }
        }
        return DuoPolicy.dotRows(state, dualSignalDots)
    }
    private val centerDots get() = cellularDots && content?.wifiLevel == null
    private fun centralDotScale() = COMPACT_RING_SCALE * sizes.cellular


    private fun dotX(index: Int, rows: Int): Float = if (centerDots)
        CENTER + (index - 1.5f) * DUAL_DOT_COLUMN_PITCH * centralDotScale()
        else if (rows == 1) SIGNAL_DOT_X[index] else CENTER + (index - 1.5f) * DUAL_DOT_COLUMN_PITCH
    private fun dotY(index: Int, row: Int, rows: Int): Float = if (centerDots)
        COMPACT_RING_CENTER_Y + (CELL_SIGNAL_CENTER_Y - CENTER) * COMPACT_RING_SCALE +
            (row - (rows - 1) / 2f) * DUAL_DOT_ROW_PITCH * centralDotScale()
        else if (rows == 1) SIGNAL_DOT_Y[index] else DUAL_DOT_TOP + row * DUAL_DOT_ROW_PITCH
    private fun dotRadius(rows: Int): Float = (if (centerDots) DUAL_DOT_RADIUS * centralDotScale()
        else if (rows == 1) SIGNAL_DOT_RADIUS else DUAL_DOT_RADIUS) *
        sizes.dots.coerceAtMost(if (rows == 1 && !centerDots) 1.5f else 1.2f)

    /**
     * Wi-Fi strength climbs from the centre mark outward: level 0 keeps the reserve outline,
     * 1 lights the centre mark, 2 adds the inner arc, and 3 or more adds the outer arc.
     */
    val compactWifiScale get() = if (signalDotRows().size > 1) .94f else 1f
    val compactWifiOffsetY get() = if (signalDotRows().size > 1) -.9f else 0f

    private fun drawWifi(canvas: Canvas, rawLevel: Int) = canvas.withSave {
        // Two SIM rows occupy more of the lower opening. Give both native and fallback Wi-Fi
        // the same smaller footprint, leaving the user's relative size control intact.
        if (!networkOnly) {
            translate(0f, compactWifiOffsetY)
            scale(compactWifiScale, compactWifiScale, CENTER, CENTER)
        }
        scale(sizes.wifi, sizes.wifi, CENTER, CENTER)
        drawWifiUnscaled(this, rawLevel)
    }

    private fun drawWifiUnscaled(canvas: Canvas, rawLevel: Int) {
        val native = nativeWifi as? NativeWifiDrawable
        if (native?.isReady() == true) {
            val half = NATIVE_WIFI_SIZE / 2f
            native.setBounds((CENTER - half).toInt(), (CENTER - half).toInt(),
                (CENTER + half).toInt(), (CENTER + half).toInt())
            native.alpha = opacity
            native.foreground = foreground
            native.draw(canvas)
            return
        }
        WifiGlyph.draw(canvas, paint, rawLevel, foreground, opacity)
    }

    /** Draw the host vector with its native aspect ratio; mirror around the ring centre. */
    private fun drawAirplane(canvas: Canvas) = canvas.withSave {
        val glyph = airplaneDrawable ?: return@withSave
        scale(if (mirrorAirplane) -sizes.airplane else sizes.airplane, sizes.airplane, CENTER, CENTER)
        val width = glyph.intrinsicWidth.coerceAtLeast(1).toFloat()
        val height = glyph.intrinsicHeight.coerceAtLeast(1).toFloat()
        val factor = 21f / maxOf(width, height)
        translate(CENTER - width * factor / 2f, CENTER - height * factor / 2f)
        scale(factor, factor)
        glyph.setBounds(0, 0, width.toInt(), height.toInt())
        glyph.setTint(foreground)
        glyph.alpha = opacity
        glyph.draw(this)
    }

    /**
     * Type text stands in for the Wi-Fi layer while the default network is cellular.
     *
     * Centre the type optically from the active font metrics. The compact cellular caller places it
     * in the open space below the smaller ring; the hand-off renderer centres it on the native type
     * target.
     */
    private val networkLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    var networkTypeface: Typeface? = Typeface.DEFAULT
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    var networkFontVariationSettings: String? = null
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    private fun drawNetworkLabel(canvas: Canvas, state: DuoContent, centerY: Float) = canvas.withSave {
        val scale = sizes.type * state.typography.scale
        scale(scale, scale, CENTER, centerY)
        drawNetworkLabelUnscaled(this, state, centerY)
    }

    private fun drawNetworkLabelUnscaled(canvas: Canvas, state: DuoContent, centerY: Float) {
        val label = state.networkLabel.orEmpty()
        if (label.isEmpty()) return
        val paint = networkLabelPaint
        paint.color = foreground
        paint.alpha = Color.alpha(foreground) * opacity / 255
        paint.textSize = LABEL_TEXT_SIZE
        // The header/strokes use a heavy paint; network text has its own system baseline.
        paint.typeface = networkTypeface ?: Typeface.DEFAULT
        paint.fontVariationSettings = networkFontVariationSettings
        state.typography.copy(sizePercent = 100f).applyTo(paint)
        val fontHeight = paint.fontMetrics.let { it.descent - it.ascent }
        if (fontHeight > LABEL_MAX_HEIGHT) paint.textSize *= LABEL_MAX_HEIGHT / fontHeight
        paint.textAlign = Paint.Align.LEFT
        val run = NetworkLabel(label, paint, small5GaEnabled, networkSuffixPaint)
        val scale = if (run.width > LABEL_MAX_WIDTH) LABEL_MAX_WIDTH / run.width else 1f
        val metrics = paint.fontMetrics
        canvas.withSave {
            translate(CENTER, centerY)
            scale(scale, scale)
            run.draw(this, -run.width / 2f, -(metrics.ascent + metrics.descent) / 2f)
        }
    }

    fun signalDotsPicture(): Picture? {
        val rows = signalDotRows()
        if (rows.isEmpty()) return null
        val key = DotKey(rows, sizes.dots, centerDots, sizes.cellular)
        if (dotsKey != key || dotsPicture == null) {
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            dotsPicture = Picture().apply {
                val canvas = beginRecording(VIEWPORT.toInt(), VIEWPORT.toInt())
                try {
                    drawSignalDots(canvas, rows, dotPaint, Color.WHITE, 255, emptySet())
                } finally { endRecording() }
            }
            dotsKey = key
        }
        return dotsPicture
    }

    private data class DotKey(val rows: List<DuoSignalRow>, val dots: Float, val center: Boolean, val cellular: Float)
    private var morphBars: DuoSignalBars? = null
    private var morphKey: DotKey? = null
    private var dotMorphs: List<DuoDotMorph> = emptyList()

    fun signalDotMorph(row: Int, bars: DuoSignalBars): DuoDotMorph? {
        val rows = signalDotRows()
        if (row !in rows.indices) return null
        val key = DotKey(rows, sizes.dots, centerDots, sizes.cellular)
        if (morphBars !== bars || morphKey != key) {
            morphBars = bars
            morphKey = key
            dotMorphs = rows.mapIndexed { rowIndex, signal ->
                DuoDotMorph((0 until SIGNAL_DOT_COUNT).map { index ->
                    DuoMorphDot(dotX(index, rows.size), dotY(index, rowIndex, rows.size), dotRadius(rows.size),
                        if (index < signal.level) 1f else SIGNAL_DOT_RESERVE)
                }, bars, signal.level)
            }
        }
        return dotMorphs[row]
    }

    fun signalDotsBounds(pictureCrop: RectF, localBounds: RectF, row: Int = 0): Boolean {
        val rows = signalDotRows().size
        if (bounds.isEmpty || row !in 0 until rows) return false
        val radius = dotRadius(rows)
        val ys = (0 until SIGNAL_DOT_COUNT).map { dotY(it, row, rows) }
        pictureCrop.set(dotX(0, rows) - radius, ys.min() - radius,
            dotX(SIGNAL_DOT_COUNT - 1, rows) + radius, ys.max() + radius)
        val side = min(bounds.width(), bounds.height()).toFloat()
        val scale = side / VIEWPORT
        localBounds.set(pictureCrop.left * scale, pictureCrop.top * scale,
            pictureCrop.right * scale, pictureCrop.bottom * scale)
        localBounds.offset(bounds.left + (bounds.width() - side) / 2f, bounds.top + (bounds.height() - side) / 2f)
        return true
    }

    /** Matching crop in recorded-picture coordinates and this drawable's local view coordinates. */
    fun signalRowBounds(row: Int, pictureCrop: RectF, localBounds: RectF): Boolean {
        val commands = cellularSignalPicture ?: return false
        val rows = content?.cellularSignalLevels?.size ?: return false
        if (row !in 0 until rows || bounds.isEmpty) return false
        val top = if (rows > 1 && row == 1) cellularSignalSplit else 0f
        val bottom = if (rows > 1 && row == 0) cellularSignalSplit else 1f
        pictureCrop.set(0f, top * commands.height, commands.width.toFloat(), bottom * commands.height)
        val side = min(bounds.width(), bounds.height()).toFloat()
        val scale = side / VIEWPORT
        val left = bounds.left + (bounds.width() - side) / 2f
        val y = bounds.top + (bounds.height() - side) / 2f
        val signalSize = CELL_SIGNAL_SIZE * sizes.cellular
        val signalWidth = signalSize * signalAspect(commands)
        val signalTop = CELL_SIGNAL_CENTER_Y - signalSize / 2f
        localBounds.set(
            left + (CENTER - signalWidth / 2f * COMPACT_RING_SCALE) * scale,
            y + (COMPACT_RING_CENTER_Y + (signalTop + signalSize * top - CENTER) * COMPACT_RING_SCALE) * scale,
            left + (CENTER + signalWidth / 2f * COMPACT_RING_SCALE) * scale,
            y + (COMPACT_RING_CENTER_Y + (signalTop + signalSize * bottom - CENTER) * COMPACT_RING_SCALE) * scale)
        return true
    }

    private fun signalAspect(picture: Picture): Float =
        if (picture.height > 0) picture.width.toFloat() / picture.height else 1f

    private fun drawCellularSignal(canvas: Canvas, state: DuoContent) = canvas.withSave {
        scale(sizes.cellular, sizes.cellular, CENTER, CELL_SIGNAL_CENTER_Y)
        drawCellularSignalUnscaled(this, state)
    }

    private fun drawCellularSignalUnscaled(canvas: Canvas, state: DuoContent) {
        val picture = cellularSignalPicture ?: defaultSignal?.takeIf { it.first == state.cellularSignalLevels }?.second
            ?: SignalGlyphs.default.picture(state.cellularSignalLevels.take(2)).also {
                defaultSignal = state.cellularSignalLevels to it
            }
        val split = if (cellularSignalPicture == null) DEFAULT_SIGNAL_SPLIT else cellularSignalSplit
        if (signalFilterColor != foreground) {
            signalFilterColor = foreground
            signalColorFilter = PorterDuffColorFilter(foreground, PorterDuff.Mode.SRC_IN)
        }
        signalPaint.colorFilter = signalColorFilter
        signalPaint.alpha = opacity
        // Families differ in width (iOS is wider than HyperOS's square canvas); keep the height.
        val halfWidth = CELL_SIGNAL_SIZE * signalAspect(picture) / 2f
        signalBounds.set(CENTER - halfWidth, CELL_SIGNAL_CENTER_Y - CELL_SIGNAL_SIZE / 2f,
            CENTER + halfWidth, CELL_SIGNAL_CENTER_Y + CELL_SIGNAL_SIZE / 2f)
        val count = canvas.saveLayer(signalBounds, signalPaint)
        try {
            val rows = state.cellularSignalLevels.size.coerceAtMost(2)
            for (row in 0 until rows) {
                if (row in hiddenSignalRows) continue
                canvas.withSave {
                    if (rows == 2) {
                        val divider = signalBounds.top + signalBounds.height() * split
                        clipRect(signalBounds.left, if (row == 0) signalBounds.top else divider,
                            signalBounds.right, if (row == 0) divider else signalBounds.bottom)
                    }
                    drawPicture(picture, signalBounds)
                }
            }
        } finally { canvas.restoreToCount(count) }
    }

    private fun drawInnerBattery(canvas: Canvas) = canvas.withSave {
        scale(sizes.battery, sizes.battery, CENTER, CENTER)
        drawInnerBatteryUnscaled(this)
    }

    private fun drawInnerBatteryUnscaled(canvas: Canvas) {
        val drawable = innerBatteryDrawable
        if (drawable != null) {
            val intrinsicWidth = drawable.intrinsicWidth
            val intrinsicHeight = drawable.intrinsicHeight
            val ratio = if (intrinsicWidth > 0 && intrinsicHeight > 0)
                intrinsicWidth.toFloat() / intrinsicHeight else FALLBACK_BATTERY_RATIO
            val width = min(BATTERY_GLYPH_MAX_WIDTH, BATTERY_GLYPH_MAX_HEIGHT * ratio)
            val height = width / ratio
            val left = (CENTER - width / 2f).roundToInt()
            val top = (CENTER - height / 2f).roundToInt()
            batteryBounds.set(drawable.bounds)
            try {
                drawable.setBounds(left, top, (CENTER + width / 2f).roundToInt(),
                    (CENTER + height / 2f).roundToInt())
                drawable.alpha = opacity
                drawable.draw(canvas)
            } finally {
                drawable.bounds = batteryBounds
            }
            return
        }

        error("Host battery drawing is unavailable")
    }

    /** The same per-SIM geometry feeds center cellular dots and lower Wi-Fi signal dots. */
    private fun drawSignalDots(canvas: Canvas, rows: List<DuoSignalRow> = signalDotRows(),
                               brush: Paint = paint, tint: Int = foreground, alpha: Int = opacity,
                               hidden: Set<Int> = hiddenDotRows) {
        brush.style = Paint.Style.FILL
        brush.color = tint
        val active = Color.alpha(tint) * alpha / 255f
        rows.forEachIndexed { rowIndex, row ->
            if (rowIndex !in hidden) for (index in 0 until SIGNAL_DOT_COUNT) {
                brush.alpha = (active * if (index < row.level) 1f else SIGNAL_DOT_RESERVE).toInt()
                canvas.drawCircle(dotX(index, rows.size), dotY(index, rowIndex, rows.size), dotRadius(rows.size), brush)
            }
        }
    }

    override fun setAlpha(alpha: Int) {
        val next = alpha.coerceIn(0, 255)
        if (opacity != next) { opacity = next; invalidateSelf() }
    }

    // Semantic battery colours are deliberately exempt from a whole-icon colour filter.
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    internal companion object {
        /** Authored square; [draw] scales it onto the bounds by the smaller side. */
        const val VIEWPORT = 32f
        const val CENTER = 16f

        /** Ring: outer diameter 31.2u. Rounded caps leave an apparent ~110-degree bottom gap. */
        const val TRACK_RADIUS = 14.6f
        const val TRACK_STROKE = 2.45f
        const val DUAL_DOT_COLUMN_PITCH = 3.6f
        const val DUAL_DOT_ROW_PITCH = 3.1f
        const val DUAL_DOT_TOP = 22.7f
        const val DUAL_DOT_RADIUS = 1.1f
        const val TRACK_START = 149f
        const val TRACK_SWEEP = 242f
        const val TRACK_RESERVE = 0.20f

        // Keep the cellular label in the compact glyph's lower opening. The metric-derived baseline
        // keeps it optically aligned even when MIUI swaps the concrete typeface implementation.
        const val LABEL_TEXT_SIZE = 10.5f
        const val LABEL_MAX_WIDTH = 17.0f
        const val LABEL_MAX_HEIGHT = 10.2f
        /** The type sits in the lower opening; the signal remains centred in the ring. */
        const val NATIVE_WIFI_SIZE = 16f
        const val LABEL_CENTER_Y = 25.0f

        // Leave real headroom for the bolt above the arc, with the full path inside the viewport.
        const val COMPACT_RING_SCALE = 0.86f
        const val COMPACT_RING_CENTER_Y = 16f
        const val CELL_SIGNAL_SIZE = 18f
        /** HyperOS's row split; the fallback before an artwork reports its own. */
        val DEFAULT_SIGNAL_SPLIT get() = SignalGlyphs.default.split
        const val CELL_SIGNAL_CENTER_Y = 15.0f

        const val BATTERY_GLYPH_MAX_WIDTH = 20.0f
        const val BATTERY_GLYPH_MAX_HEIGHT = 12.0f
        const val FALLBACK_BATTERY_RATIO = 1.8f

        const val SIGNAL_DOT_COUNT = 4
        const val SIGNAL_DOT_RADIUS = 1.35f
        const val SIGNAL_DOT_RESERVE = 0.28f
        val SIGNAL_DOT_X: FloatArray get() = DuoDotGeometry.x
        val SIGNAL_DOT_Y: FloatArray get() = DuoDotGeometry.y
    }
}
