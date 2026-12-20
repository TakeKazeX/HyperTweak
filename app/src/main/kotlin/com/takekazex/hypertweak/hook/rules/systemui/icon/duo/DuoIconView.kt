package com.takekazex.hypertweak.hook.rules.systemui.icon.duo

import com.takekazex.hypertweak.presentation.icon.duo.DuoContent
import com.takekazex.hypertweak.presentation.icon.duo.DuoDrawable
import com.takekazex.hypertweak.presentation.icon.duo.DuoGlyphs
import com.takekazex.hypertweak.presentation.icon.duo.DuoLayout
import com.takekazex.hypertweak.presentation.icon.duo.DuoRenderLayer

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Picture
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import android.view.MotionEvent
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.takekazex.hypertweak.presentation.icon.duo.DuoSizes
import android.widget.TextView
import androidx.core.view.isVisible
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.settings.contract.IconSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import kotlin.math.ceil
import kotlin.math.roundToInt

// Published on settings acceptance; hook callbacks perform no storage reads.
private val settingIconMirrorAirplane by hookSetting(false) { Preferences.iconConfig().boolean(IconSettingsKeys.KEY_ICON_MIRROR_AIRPLANE) }

internal fun prepareDuoIconViewSettings() { settingIconMirrorAirplane }

/** Draws Duo content and percentage text without owning host hooks. */
internal class DuoIconView(context: Context) : View(context) {
    private val tapGesture = DuoTapGesture(this)
    fun setClickTarget(root: View?) {
        tapGesture.setTarget(root)
        isClickable = root != null
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean = runCatching {
        if (isClickable) when (tapGesture.onTouch(event)) {
            DuoTapGesture.Result.CLICK -> { performClick(); true }
            DuoTapGesture.Result.HANDLED -> true
            DuoTapGesture.Result.IGNORED -> false
        } else super.onTouchEvent(event)
    }.getOrElse {
        tapGesture.cancel()
        DebugLog.w(TAG, "Duo touch dispatch failed", it)
        false
    }

    val icon = DuoDrawable().also {
        it.callback = this
        it.mirrorAirplane = settingIconMirrorAirplane
    }
    var drawFailed: ((Throwable) -> Unit)? = null
    private var reportedDrawFailure = false
    /** User glyph height in dp; both measurement and explicit layout derive their box from it. */
    var iconSizeDp = DuoLayout.DEFAULT_ICON_SIZE_DP.toFloat()
    /** Space before the icon in dp (negative pulls neighbouring icons closer); SystemUI sets the default. */
    var marginStartDp = 0f
    fun startGapPx(): Int = DuoLayout.marginStartPx(resources.displayMetrics.density, marginStartDp)
    /** The collapsed animation copy must retain HOME's actual glyph size. */
    var sourceIconSidePx: Int? = null
        set(value) {
            val next = value?.takeIf { it > 0 }
            if (field == next) return
            field = next
            requestLayout()
            invalidate()
        }
    fun desiredIconSidePx(): Int = sourceIconSidePx ?:
        DuoLayout.iconSizePx(resources.displayMetrics.density, iconSizeDp)
    /** The airplane is shown by another owner (the lockscreen carrier glyph) or is travelling. */
    var airplaneYielded = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    fun drawnIconSidePx(): Int = sourceIconSidePx ?: minOf(height, desiredIconSidePx())

    var powerInMotion = false
        set(value) { if (field != value) { field = value; invalidate() } }
    private val transition = DuoNetworkTransition()
    private val transportMotion = DuoTransportSignalMotion()
    var transportRows: List<com.takekazex.hypertweak.presentation.icon.duo.SignalBarMorph> = emptyList()
    var transportBars: com.takekazex.hypertweak.presentation.icon.duo.DuoSignalBars? = null
    private var retainedWifi: Drawable? = null
    private val contentLayers = LinkedHashMap<DuoRepresentation, DuoDrawable>()
    private val ring = DuoDrawable(DuoRenderLayer.POWER_TRACK)
    private val percentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val percentMarkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val percentInk = Rect()
    private val duoPercent = DuoGlyphs.Run(DuoGlyphs.SEMIBOLD, 13f)
    private val duoPercentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val percentFrame = RectF()
    private var percentText = ""
    private var percentMark = ""
    private var percentLetterSpacing = 0f
    private var percentMarkLetterSpacing = 0f
    private var percentMarkVerticalOffset = 0f
    private var percentGapPx = 0f
    private var percentBelow = false
    private var animator: ValueAnimator? = null

    /** Options a settings change can switch; any difference crossfades from the previous frame. */
    internal data class SettingsState(
        val topPercent: Boolean, val cellularDots: Boolean, val dualDots: Boolean,
        val mirrorAirplane: Boolean, val batteryOnly: Boolean, val percent: String,
        val percentBelow: Boolean, val sizes: DuoSizes, val iconSizeDp: Float,
        val marginStartDp: Float
    ) {
        fun sameArtwork(other: SettingsState) =
            copy(sizes = other.sizes, iconSizeDp = other.iconSizeDp,
                marginStartDp = other.marginStartDp) == other
    }

    /** What is drawn now, including an in-flight resize; the starting point of the next change. */
    fun settingsState() = settingsState(icon.sizes, iconSizeDp, marginStartDp)

    private fun settingsState(sizes: DuoSizes, dp: Float, marginDp: Float) = SettingsState(icon.showTopPercent,
        icon.dualCenterDots, icon.dualSignalDots, icon.mirrorAirplane, icon.batteryOnly,
        percentText + percentMark, percentBelow, sizes, dp, marginDp)

    private var settingsSnapshot: Picture? = null
    private var snapshotWidth = 0
    private var snapshotHeight = 0
    private var settingsFade = 1f
    private var settingsAnimator: ValueAnimator? = null
    private var sizesFrom: DuoSizes? = null
    private var sizesTarget = DuoSizes()
    private var iconSizeFrom = 0f
    private var iconSizeTarget = iconSizeDp
    private var marginStartFrom = 0f
    private var marginStartTarget = marginStartDp
    private val addPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }

    /** Records the frame the user currently sees, before a settings change mutates it. */
    fun captureSettingsFrame(): Picture? {
        if (!isAttachedToWindow || !isLaidOut || width <= 0 || height <= 0 ||
            !ValueAnimator.areAnimatorsEnabled()) return null
        return runCatching {
            Picture().also { picture ->
                // Includes a crossfade still in flight, so a quick second toggle retargets smoothly.
                drawWithSettingsTransition(picture.beginRecording(width, height))
                picture.endRecording()
            }
        }.onFailure { DebugLog.w(TAG, "Duo settings frame capture failed", it) }.getOrNull()
    }

    /**
     * Animates from [before] to the options now applied. Sizes interpolate per component and the
     * glyph box resizes along with them; switched artwork (percent, dots, mirror) crossfades from
     * [frame] additively, so the unchanged ring keeps its full opacity throughout.
     */
    fun animateSettingsChange(before: SettingsState, frame: Picture?) {
        val after = settingsState(sizesTarget, iconSizeTarget, marginStartTarget)
        if (after == before || frame == null) return
        val crossfade = !before.sameArtwork(after)
        val resize = before.sizes != after.sizes || before.iconSizeDp != after.iconSizeDp ||
            before.marginStartDp != after.marginStartDp
        settingsAnimator?.cancel()
        if (crossfade) {
            settingsSnapshot = frame
            snapshotWidth = width
            snapshotHeight = height
            settingsFade = 0f
        }
        if (resize) {
            sizesFrom = before.sizes
            iconSizeFrom = before.iconSizeDp
            marginStartFrom = before.marginStartDp
            applyAnimatedSizes(0f)
        }
        settingsAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SETTINGS_TRANSITION_MS
            interpolator = PathInterpolator(0.25f, 0.1f, 0.25f, 1f)
            addUpdateListener {
                val fraction = it.animatedValue as Float
                if (crossfade) settingsFade = fraction
                if (resize) applyAnimatedSizes(fraction)
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) = finishSettingsTransition()
            })
            start()
        }
    }

    /** The settled component sizes; an in-flight resize keeps drawing its interpolated value. */
    fun setSizes(target: DuoSizes) {
        sizesTarget = target
        if (sizesFrom == null) icon.sizes = target
    }

    /** The settled glyph height; an in-flight resize keeps measuring its interpolated value. */
    fun setIconSize(dp: Float) {
        iconSizeTarget = dp
        if (sizesFrom == null && iconSizeDp != dp) {
            iconSizeDp = dp
            requestLayout()
        }
    }

    /** The settled start margin; an in-flight resize keeps measuring its interpolated value. */
    fun setMarginStart(dp: Float) {
        marginStartTarget = dp
        if (sizesFrom == null && marginStartDp != dp) {
            marginStartDp = dp
            requestLayout()
        }
    }

    private fun applyAnimatedSizes(fraction: Float) {
        val from = sizesFrom ?: return
        icon.sizes = DuoSizes.lerp(from, sizesTarget, fraction)
        val dp = iconSizeFrom + (iconSizeTarget - iconSizeFrom) * fraction
        val marginDp = marginStartFrom + (marginStartTarget - marginStartFrom) * fraction
        var layoutChanged = false
        if (dp != iconSizeDp) {
            iconSizeDp = dp
            layoutChanged = true
        }
        if (marginDp != marginStartDp) {
            marginStartDp = marginDp
            layoutChanged = true
        }
        if (layoutChanged) requestLayout()
    }

    private fun finishSettingsTransition() {
        settingsSnapshot = null
        settingsFade = 1f
        if (sizesFrom != null) {
            sizesFrom = null
            icon.sizes = sizesTarget
            var layoutChanged = false
            if (iconSizeDp != iconSizeTarget) {
                iconSizeDp = iconSizeTarget
                layoutChanged = true
            }
            if (marginStartDp != marginStartTarget) {
                marginStartDp = marginStartTarget
                layoutChanged = true
            }
            if (layoutChanged) requestLayout()
        }
        invalidate()
    }

    /** Mirrors the native percent TextViews beside the glyph or below an expanded battery ring. */
    fun setPercent(
        enabled: Boolean,
        below: Boolean,
        container: View?,
        value: TextView?,
        mark: TextView?,
        fallbackText: String? = null,
        hideMark: Boolean = false
    ) {
        val rawText = value?.text?.toString().orEmpty()
        val nextText = rawText.ifBlank { fallbackText.orEmpty() }
        val sourceReady = nextText.isNotEmpty()
        val activeValue = value?.takeIf {
            enabled && sourceReady && (below ||
                (container?.isVisible == true && it.isVisible))
        }
        val drawValue = enabled && sourceReady && (below || activeValue != null)
        val activeMark = mark?.takeIf {
            !hideMark && drawValue && (below || it.isVisible)
        }
        val nextMark = if (drawValue) activeMark?.text?.toString().orEmpty().ifBlank {
            if (below && !hideMark) "%" else ""
        } else ""
        val nextLetterSpacing = activeValue?.letterSpacing ?: 0f
        val nextMarkLetterSpacing = activeMark?.letterSpacing ?: 0f
        val density = resources.displayMetrics.density
        val oldSlot = leadingPercentSlotWidthPx()
        val changed = percentBelow != (below && drawValue) ||
            percentText != (if (drawValue) nextText else "") ||
            percentMark != nextMark ||
            percentLetterSpacing != nextLetterSpacing ||
            percentMarkLetterSpacing != nextMarkLetterSpacing ||
            (activeValue != null && (percentPaint.textSize != activeValue.textSize ||
                percentPaint.typeface != activeValue.typeface ||
                percentPaint.color != activeValue.currentTextColor)) ||
            (below && drawValue && activeValue == null && percentPaint.color != icon.foreground) ||
            (activeMark != null && (percentMarkPaint.textSize != activeMark.textSize ||
                percentMarkPaint.typeface != activeMark.typeface ||
                percentMarkPaint.color != activeMark.currentTextColor))
        if (activeValue != null) {
            percentPaint.set(activeValue.paint)
            percentPaint.color = activeValue.currentTextColor
            percentText = nextText
            percentLetterSpacing = nextLetterSpacing
        } else if (below && drawValue) {
            percentPaint.textSize = 12f * resources.displayMetrics.density * resources.configuration.fontScale
            percentPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            percentPaint.color = icon.foreground
            percentText = nextText
            percentLetterSpacing = 0f
        } else {
            percentText = ""
            percentLetterSpacing = 0f
        }
        if (activeMark != null) {
            percentMarkPaint.set(activeMark.paint)
            percentMarkPaint.color = activeMark.currentTextColor
            percentMark = nextMark
            percentMarkLetterSpacing = nextMarkLetterSpacing
            percentMarkVerticalOffset = (activeMark.paddingTop - activeMark.paddingBottom) / 2f
        } else {
            percentMark = ""
            percentMarkLetterSpacing = 0f
            percentMarkVerticalOffset = 0f
            if (below && drawValue) {
                percentMarkPaint.set(percentPaint)
                percentMarkPaint.textSize = percentPaint.textSize * 0.72f
                percentMarkLetterSpacing = 0f
            }
        }
        percentBelow = below && drawValue
        percentGapPx = if (percentText.isNotEmpty() && !percentBelow) 2f * density else 0f
        if (oldSlot != leadingPercentSlotWidthPx()) requestLayout()
        if (changed || oldSlot != leadingPercentSlotWidthPx()) invalidate()
    }

    /** Width added before the icon, excluding the view's own start/end padding. */
    fun leadingPercentSlotWidthPx(): Int {
        if (percentText.isEmpty() || percentBelow) return 0
        val width = spacedTextWidth(percentText, percentPaint, percentLetterSpacing) +
            spacedTextWidth(percentMark, percentMarkPaint, percentMarkLetterSpacing) + percentGapPx
        return ceil(width.toDouble()).toInt().coerceAtLeast(0)
    }

    private fun spacedTextWidth(text: String, paint: Paint, letterSpacing: Float): Float =
        if (text.isEmpty()) 0f else paint.measureText(text) +
            letterSpacing * paint.textSize * (text.length - 1).coerceAtLeast(0)

    private fun drawSpacedText(canvas: Canvas, text: String, startX: Float, baseline: Float,
                               paint: Paint, letterSpacing: Float) {
        if (text.isEmpty()) return
        if (letterSpacing == 0f || text.length == 1) {
            canvas.drawText(text, startX, baseline, paint)
            return
        }
        var x = startX
        text.forEachIndexed { index, character ->
            val value = character.toString()
            canvas.drawText(value, x, baseline, paint)
            x += paint.measureText(value)
            if (index < text.lastIndex) x += letterSpacing * paint.textSize
        }
    }

    private fun centeredBaseline(paint: Paint, offset: Float = 0f): Float {
        val metrics = paint.fontMetrics
        return height / 2f - (metrics.ascent + metrics.descent) / 2f + offset
    }

    fun setBatteryOnly(enabled: Boolean, drawable: Drawable?) {
        val nextDrawable = drawable.takeIf { enabled }
        val changed = icon.batteryOnly != enabled || icon.innerBatteryDrawable !== nextDrawable
        icon.batteryOnly = enabled
        icon.innerBatteryDrawable = nextDrawable
        if (changed) invalidate()
    }

    fun submit(content: DuoContent, small5GaEnabled: Boolean, cellularSignal: Picture?,
               cellularSignalSplit: Float = DuoDrawable.DEFAULT_SIGNAL_SPLIT) {
        if (icon.content == content && icon.cellularSignalPicture === cellularSignal &&
            icon.cellularSignalSplit == cellularSignalSplit && icon.small5GaEnabled == small5GaEnabled) return
        if (content.wifiLevel != null && icon.nativeWifi != null) retainedWifi = icon.nativeWifi
        icon.small5GaEnabled = small5GaEnabled
        icon.content = content
        icon.cellularSignalPicture = cellularSignal
        icon.cellularSignalSplit = cellularSignalSplit
        val key = DuoRepresentation.of(content)
        contentLayers.getOrPut(key) { DuoDrawable() }.apply {
            this.content = content
            cellularSignalPicture = cellularSignal
            this.cellularSignalSplit = cellularSignalSplit
        }
        if (transition.submit(key, ValueAnimator.areAnimatorsEnabled())) {
            animator?.cancel()
            animator = ValueAnimator.ofFloat(0f, DuoNetworkTransition.MAX_DURATION_MS.toFloat()).apply {
                duration = DuoNetworkTransition.MAX_DURATION_MS
                // The animator supplies the system-scaled clock; the transition owns its smooth curve.
                interpolator = LinearInterpolator()
                addUpdateListener {
                    val settled = transition.advanceTime((it.animatedValue as Float).toLong())
                    if (settled) it.cancel()
                    pruneLayers()
                    invalidate()
                }
                start()
            }
        }
        pruneLayers()
        invalidate()
    }

    private fun pruneLayers() {
        val target = icon.content?.let(DuoRepresentation::of)
        contentLayers.keys.removeAll { it != target && it !in transition.weights }
    }

    fun finishTransition() {
        animator?.cancel()
        animator = null
        transition.finish()
        pruneLayers()
    }

    override fun onDetachedFromWindow() {
        tapGesture.setTarget(null)
        finishTransition()
        settingsAnimator?.cancel()
        settingsAnimator = null
        finishSettingsTransition()
        super.onDetachedFromWindow()
    }
    override fun verifyDrawable(who: android.graphics.drawable.Drawable): Boolean = who === icon || super.verifyDrawable(who)
    /** The carrier takes the retained battery's box in full; the drawable fits its glyph. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desired = desiredIconSidePx()
        // WRAP_CONTENT must report an intrinsic desired size. Feeding MeasureSpec.getSize()
        // back into resolveSize() makes an AT_MOST spec consume the parent's whole allowance.
        // position() aligns the box with the current parent's end edge once active.
        setMeasuredDimension(
            resolveSize(maxOf(desired + startGapPx() + leadingPercentSlotWidthPx(),
                suggestedMinimumWidth, 1), widthMeasureSpec),
            resolveSize(maxOf(desired, suggestedMinimumHeight), heightMeasureSpec)
        )
    }
    override fun onDraw(canvas: Canvas) = drawWithSettingsTransition(canvas)

    private fun drawWithSettingsTransition(canvas: Canvas) {
        val snapshot = settingsSnapshot
        if (snapshot == null) {
            drawContent(canvas)
            return
        }
        val fade = settingsFade.coerceIn(0f, 1f)
        val save = canvas.saveLayer(null, null)
        try {
            canvas.save()
            // The glyph is anchored to its end edge, so a resized box keeps the old frame aligned.
            val dx = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) 0f else (width - snapshotWidth).toFloat()
            canvas.translate(dx, (height - snapshotHeight) / 2f)
            canvas.saveLayerAlpha(null, ((1f - fade) * 255f).roundToInt())
            canvas.drawPicture(snapshot)
            canvas.restore()
            canvas.restore()
            addPaint.alpha = (fade * 255f).roundToInt()
            canvas.saveLayer(null, addPaint)
            drawContent(canvas)
        } finally {
            canvas.restoreToCount(save)
        }
    }

    private fun drawContent(canvas: Canvas) {
        val iconSide = drawnIconSidePx()
        val iconTop = (height - iconSide) / 2
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        val iconLeft = if (rtl) paddingLeft else width - paddingRight - iconSide
        icon.setBounds(iconLeft, iconTop, iconLeft + iconSide, iconTop + iconSide)
        runCatching {
            // The ring is stable; only network representations crossfade.
            ring.batteryOnly = icon.batteryOnly
            ring.topIndicatorsEnabled = icon.topIndicatorsEnabled
            ring.showTopPercent = icon.showTopPercent
            ring.sizes = icon.sizes
            ring.content = icon.content
            ring.foreground = icon.foreground
            ring.bounds = icon.bounds
            if (!powerInMotion) ring.draw(canvas)
            transition.weights.forEach { (key, weight) ->
                contentLayers[key]?.takeUnless { powerInMotion && icon.batteryOnly }?.apply {
                    sizes = icon.sizes
                    hidePowerTrack = true
                    hiddenSignalRows = icon.hiddenSignalRows
                    hideNetwork = icon.hideNetwork
                    hideAirplane = icon.hideAirplane || airplaneYielded
                    hideSignalDots = icon.hideSignalDots
                    hiddenDotRows = icon.hiddenDotRows
                    topIndicatorsEnabled = icon.topIndicatorsEnabled
                    showTopPercent = icon.showTopPercent
                    dualSignalDots = icon.dualSignalDots
                    dualCenterDots = icon.dualCenterDots
                    batteryOnly = icon.batteryOnly
                    innerBatteryDrawable = icon.innerBatteryDrawable
                    bounds = icon.bounds
                    foreground = icon.foreground
                    nativeWifi = retainedWifi ?: icon.nativeWifi
                    small5GaEnabled = icon.small5GaEnabled
                    mirrorAirplane = icon.mirrorAirplane
                    alpha = (weight * 255).roundToInt()
                }
            }
            val cell = transition.weights.entries.filter { !it.key.wifi && !it.key.airplane }
                .maxByOrNull { it.value }?.key?.let(contentLayers::get)
            val wifi = transition.weights.entries.filter { it.key.wifi && !it.key.airplane }
                .maxByOrNull { it.value }?.key?.let(contentLayers::get)
            val wifiFraction = transition.weights.filterKeys { it.wifi }.values.sum()
            val travel = cell != null && wifi != null && !icon.batteryOnly &&
                !icon.hideNetwork && !icon.hideSignalDots && icon.hiddenSignalRows.isEmpty() &&
                icon.hiddenDotRows.isEmpty() && transition.weights.keys.none { it.airplane } &&
                wifiFraction > 0f && wifiFraction < 1f &&
                transportMotion.prepare(cell, wifi, transportRows, transportBars)
            transition.weights.keys.forEach { key ->
                contentLayers[key]?.takeUnless { powerInMotion && icon.batteryOnly }?.apply {
                    if (travel) {
                        // The shared moving contours replace both stationary signal copies.
                        hiddenSignalRows = setOf(0, 1)
                        hiddenDotRows = setOf(0, 1)
                        if (key.wifi) hideSignalDots = true
                        val total = if (key.wifi) wifiFraction else 1f - wifiFraction
                        val phase = if (key.wifi) DuoTransportPhases.wifiOpacity(wifiFraction)
                            else DuoTransportPhases.labelOpacity(wifiFraction)
                        alpha = (transition.weights.getValue(key) / total * phase * 255f).roundToInt()
                    }
                    draw(canvas)
                }
            }
            if (travel) transportMotion.draw(canvas, wifiFraction)
            if (percentBelow && percentText.isNotEmpty() && !powerInMotion) {
                drawPercentBelow(canvas, iconLeft, iconSide, iconTop)
            } else if (!percentBelow && percentText.isNotEmpty()) {
                val startX = if (rtl) iconLeft + iconSide + percentGapPx else startGapPx().toFloat()
                drawSpacedText(canvas, percentText, startX, centeredBaseline(percentPaint),
                    percentPaint, percentLetterSpacing)
                val markX = startX + spacedTextWidth(percentText, percentPaint, percentLetterSpacing)
                drawSpacedText(canvas, percentMark, markX,
                    centeredBaseline(percentMarkPaint, percentMarkVerticalOffset),
                    percentMarkPaint, percentMarkLetterSpacing)
            }
        }.onFailure { error ->
            if (!reportedDrawFailure) {
                reportedDrawFailure = true
                DebugLog.w(TAG, "Duo view draw failed", error)
            }
            drawFailed?.invoke(error)
        }
    }

    /**
     * Control-centre number in the Duo style: a 13 pt semibold rounded run whose line top sits 33 pt into
     * the 47 pt item, inside the ring's lower opening, as on iPhone Duo.
     */
    private fun usesDuoPercent(): Boolean {
        if (!percentBelow || !icon.topIndicatorsEnabled || percentText.isEmpty()) return false
        duoPercent.set(percentText)
        return true
    }

    private fun duoPercentInk(iconSide: Int, out: RectF) {
        val unit = iconSide / DuoDrawable.VIEWPORT
        val scale = unit * icon.sizes.percent
        val cy = (DUO_PERCENT_BASELINE + duoPercent.baselineCenterY) * unit
        val ink = duoPercent.bounds
        out.set(iconSide / 2f + ink.left * scale, cy + ink.top * scale,
            iconSide / 2f + ink.right * scale, cy + ink.bottom * scale)
    }

    /** Uses the same text paint and fitting as the settled expanded percentage. */
    fun belowPercentBounds(out: RectF): Boolean {
        val side = drawnIconSidePx()
        if (usesDuoPercent()) {
            duoPercentInk(side, out)
            return true
        }
        val metrics = belowPercentMetrics(side) ?: return false
        // Match actual ink rather than font ascent/descent: using line height makes the
        // moving header grow too large before it hands over to the expanded number.
        val startX = -metrics.width / 2f
        percentPaint.getTextBounds(percentText, 0, percentText.length, percentInk)
        val tracking = percentLetterSpacing * percentPaint.textSize * (percentText.length - 1).coerceAtLeast(0)
        out.set(startX + percentInk.left, metrics.baseline + percentInk.top,
            startX + percentInk.right + tracking, metrics.baseline + percentInk.bottom)
        if (percentMark.isNotEmpty()) {
            percentMarkPaint.getTextBounds(percentMark, 0, percentMark.length, percentInk)
            val markX = startX + metrics.valueWidth
            val markY = metrics.baseline + percentMarkVerticalOffset
            val markTracking = percentMarkLetterSpacing * percentMarkPaint.textSize * (percentMark.length - 1).coerceAtLeast(0)
            out.union(markX + percentInk.left, markY + percentInk.top,
                markX + percentInk.right + markTracking, markY + percentInk.bottom)
        }
        out.set(out.left * metrics.scale, out.top * metrics.scale,
            out.right * metrics.scale, out.bottom * metrics.scale)
        out.offset(side / 2f, side * PERCENT_BELOW_CENTER_Y)
        return true
    }

    fun drawBelowPercent(canvas: Canvas) {
        if (percentBelow && percentText.isNotEmpty()) drawPercentBelow(canvas, 0, drawnIconSidePx(), 0)
    }

    private data class BelowPercentMetrics(val valueWidth: Float, val width: Float, val height: Float,
                                          val baseline: Float, val scale: Float)
    private fun belowPercentMetrics(iconSide: Int): BelowPercentMetrics? {
        if (!percentBelow || percentText.isEmpty()) return null
        val valueWidth = spacedTextWidth(percentText, percentPaint, percentLetterSpacing)
        val width = valueWidth + spacedTextWidth(percentMark, percentMarkPaint, percentMarkLetterSpacing)
        val valueMetrics = percentPaint.fontMetrics
        val markMetrics = percentMarkPaint.fontMetrics
        val height = maxOf(valueMetrics.descent - valueMetrics.ascent, markMetrics.descent - markMetrics.ascent)
        if (width <= 0f || height <= 0f) return null
        val scale = minOf(1f, iconSide * PERCENT_BELOW_MAX_WIDTH_FRACTION / width,
            iconSide * PERCENT_BELOW_MAX_HEIGHT_FRACTION / height) * icon.sizes.percent
        return BelowPercentMetrics(valueWidth, width, height, -(valueMetrics.ascent + valueMetrics.descent) / 2f, scale)
    }

    private fun drawPercentBelow(canvas: Canvas, iconLeft: Int, iconSide: Int, iconTop: Int) {
        if (usesDuoPercent()) {
            duoPercentInk(iconSide, percentFrame)
            val scale = iconSide / DuoDrawable.VIEWPORT * icon.sizes.percent
            DuoGlyphs.draw(canvas, duoPercentPaint, duoPercent.ink, iconLeft + percentFrame.centerX(),
                iconTop + percentFrame.centerY(), scale, percentPaint.color, 255)
            return
        }
        val metrics = belowPercentMetrics(iconSide) ?: return
        val save = canvas.save()
        try {
            canvas.translate(iconLeft + iconSide / 2f, iconTop + iconSide * PERCENT_BELOW_CENTER_Y)
            canvas.scale(metrics.scale, metrics.scale)
            val startX = -metrics.width / 2f
            val baseline = metrics.baseline
            drawSpacedText(canvas, percentText, startX, baseline, percentPaint, percentLetterSpacing)
            val markX = startX + metrics.valueWidth
            drawSpacedText(canvas, percentMark, markX,
                baseline + percentMarkVerticalOffset, percentMarkPaint, percentMarkLetterSpacing)
        } finally {
            canvas.restoreToCount(save)
        }
    }

    private companion object {
        const val TAG = "DuoSignal"
        const val PERCENT_BELOW_MAX_WIDTH_FRACTION = 0.72f
        const val PERCENT_BELOW_MAX_HEIGHT_FRACTION = 0.42f
        const val PERCENT_BELOW_CENTER_Y = 0.84f
        /** iPhone Duo baseline: the 33 pt line top plus a 13 pt rounded ascent. */
        const val DUO_PERCENT_BASELINE = 33f + 12.378f
        const val SETTINGS_TRANSITION_MS = 320L
    }
}
