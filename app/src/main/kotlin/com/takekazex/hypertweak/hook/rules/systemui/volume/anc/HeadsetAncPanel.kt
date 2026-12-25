package com.takekazex.hypertweak.hook.rules.systemui.volume.anc

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.animation.AnimationUtils
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.rules.systemui.volume.app.AppVolumeHost
import com.takekazex.hypertweak.hook.rules.systemui.volume.app.AppVolumePanel
import com.takekazex.hypertweak.util.logging.DebugLog
import kotlin.math.abs

/**
 * Headset noise-control entry and expandable OS4 4-mode glass capsule inside `MiuiVolumeDialogView`.
 *
 * - Constant row height (`host.buttonHeight`, 40dp on OS4) keeps native button gaps untouched.
 * - Four equal-width icon slots share a single continuous sliding thumb (`thumbView`) that tracks
 *   finger X 1:1 while dragging and glides to its slot on release. [AncThumbMotion] is the only
 *   writer of its position, advanced once per frame.
 * - A non-touchable floating label pill lives in the dialog window's root overlay above the active
 *   thumb so the thumb never occludes it and it never alters `mVolumeView` height.
 * - Supports both tap-to-expand + drag/tap selection and press-and-hold / slide-left directly on
 *   the collapsed entry button to pick a mode and auto-fold on release.
 */
internal class HeadsetAncPanel(
    private val feature: HeadsetAncHooker,
    val controller: Any,
    private val host: AppVolumeHost,
) {
    private data class ModeSlot(
        val mode: HeadsetAncMode,
        val container: FrameLayout,
        val icon: ImageView,
        val iconDrawable: Drawable,
    )

    private var dialog: ViewGroup? = null
    private var container: ViewGroup? = null
    private var row: RowLayout? = null
    private var strip: FrameLayout? = null
    private var stripSurface: View? = null
    private var thumbView: View? = null
    private val thumbMotion = AncThumbMotion()
    private var thumbFallback: GradientDrawable? = null
    private var entry: FrameLayout? = null
    private var entryBlur: View? = null
    private var entryStandard: View? = null
    private var entryIcon: ImageView? = null
    private var labelOverlay: FrameLayout? = null
    private var labelText: TextView? = null
    private val entryDrawables = HashMap<HeadsetAncMode, Drawable>()
    private val slots = ArrayList<ModeSlot>(HeadsetAncMode.entries.size)
    /** Modes whose slots are laid out; all strip geometry follows this list. */
    private var laidOutModes: List<HeadsetAncMode> = HeadsetAncMode.entries
    private var motion: Any? = null
    private var mainColumn: View? = null
    private var tempColumn: View? = null
    private var nativeBadge: View? = null
    private var alignBadgeForShow = false
    private val transformMatrix = Matrix()
    private val mappedPoints = FloatArray(4)
    private val screenLoc = IntArray(2)

    private var open = false
    private var closing = false
    private var dragging = false
    private var dragMode: HeadsetAncMode? = null
    private var freeDrag = false
    private var stripDownX = 0f
    private var entryDragActive = false
    private var entryDownRawX = 0f
    private var entryDownRawY = 0f
    private var entryHoldRunnable: Runnable? = null

    private var styledOpen: Boolean? = null
    private var styledMode: HeadsetAncMode? = null
    private var lastFooter: Boolean? = null
    private val staggerTimes = LongArray(STAGGER_SAMPLES)
    private val staggerValues = FloatArray(STAGGER_SAMPLES)
    private var staggerCount = 0
    private var staggerHead = 0

    val keepOpen: Boolean get() = open || dragging

    fun attach(): Boolean {
        val view = HostAccess.readDeclared(controller, "mVolumeView") as? ViewGroup ?: return false
        val target = HostAccess.readDeclared(controller, "mVolumeContainerView") as? ViewGroup ?: return false
        if (dialog === view && row?.parent === view) {
            ensureLastInDialog(view)
            return true
        }
        detach()
        removeStale(view)
        return runCatching {
            val context = view.context
            val row = buildRow(context)
            view.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, host.buttonHeight(context)
            ).apply { gravity = Gravity.END })
            this.dialog = view
            this.container = target
            this.row = row
            motion = HostAccess.readDeclared(view, "mMotion")
            mainColumn = HostAccess.readDeclared(controller, "mVolumeContentView") as? View
            tempColumn = HostAccess.readDeclared(controller, "mTempColumnContainer") as? View
            nativeBadge = HostAccess.readDeclared(controller, "mSuperVolumeBg") as? View
            (view.parent as? FrameLayout)?.let { root ->
                removeStale(root)
                attachLabelOverlay(context, root)
            }
            applyHostStyle()
            DebugLog.d(TAG, "attached controller=${System.identityHashCode(controller)}")
            true
        }.onFailure {
            DebugLog.w(TAG, "Cannot attach headset ANC views", it)
            detach()
        }.getOrDefault(false)
    }

    private fun attachLabelOverlay(context: Context, root: FrameLayout) {
        val text = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_SP)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(LABEL_TEXT_COLOR)
            setShadowLayer(4f, 0f, 1f, LABEL_SHADOW_COLOR)
            gravity = Gravity.CENTER
            includeFontPadding = false
            isSingleLine = true
        }
        val overlay = FrameLayout(context).apply {
            tag = MARKER
            clipChildren = false
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            visibility = View.GONE
            addView(text, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START
            ))
        }
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        labelOverlay = overlay
        labelText = text
    }

    fun detach() {
        cancelEntryHold()
        row?.animate()?.cancel()
        strip?.animate()?.cancel()
        (row?.parent as? ViewGroup)?.removeView(row)
        (labelOverlay?.parent as? ViewGroup)?.removeView(labelOverlay)
        row = null
        strip = null
        stripSurface = null
        thumbView = null
        thumbFallback = null
        entry = null
        entryBlur = null
        entryStandard = null
        entryIcon = null
        labelOverlay = null
        labelText = null
        entryDrawables.clear()
        slots.clear()
        laidOutModes = HeadsetAncMode.entries
        motion = null
        mainColumn = null
        tempColumn = null
        nativeBadge = null
        alignBadgeForShow = false
        dialog = null
        container = null
        closing = false
        dragging = false
        freeDrag = false
        dragMode = null
        entryDragActive = false
        styledOpen = null
        styledMode = null
    }

    fun onShow() {
        if (!attach()) return
        cancelEntryHold()
        open = false
        closing = false
        dragging = false
        freeDrag = false
        dragMode = null
        entryDragActive = false
        alignBadgeForShow = false
        settleRow()
        settleStrip()
        feature.anc?.requestRefresh()
        sync()
    }

    fun onAncChanged() {
        if (dialog == null) return
        styledMode = null
        sync(animateRowReveal = true)
    }

    fun onSettingsChanged() {
        sync()
    }

    fun applyHostStyle() {
        val row = row ?: return
        val strip = strip ?: return
        val stripSurface = stripSurface ?: return
        val thumb = thumbView ?: return
        val thumbFallback = thumbFallback ?: return
        runCatching {
            val context = row.context
            val density = context.resources.displayMetrics.density
            val buttonWidth = host.buttonWidth(context)
            val buttonHeight = host.buttonHeight(context)
            val buttonRadius = host.buttonRadius(context).toFloat()
            val entryIconSize = host.buttonIconSize(context)
            (row.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
                params.height = buttonHeight
                params.topMargin = ringerGap()
                row.layoutParams = params
            }
            listOfNotNull(entryStandard, entryBlur).forEach { view ->
                view.layoutParams = view.layoutParams.apply {
                    width = buttonWidth
                    height = buttonHeight
                }
            }
            entryIcon?.let { icon ->
                icon.layoutParams = icon.layoutParams.apply {
                    width = entryIconSize
                    height = entryIconSize
                }
            }
            val stripWidth = stripWidthPx(context)
            val pad = dp(STRIP_PAD_DP, density)
            val innerHeight = (buttonHeight - pad * 2).coerceAtLeast(1)
            val innerRadius = innerHeight / 2f
            val slotWidth = dp(SLOT_WIDTH_DP, density)
            strip.layoutParams = (strip.layoutParams as LinearLayout.LayoutParams).apply {
                width = stripWidth
                height = buttonHeight
                marginEnd = dp(STRIP_ENTRY_GAP_DP, density)
            }
            stripSurface.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            host.styleCapsule(strip, stripSurface, buttonRadius)
            val pillOutline = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, innerRadius)
                }
            }
            thumb.layoutParams = FrameLayout.LayoutParams(slotWidth, innerHeight, Gravity.START or Gravity.CENTER_VERTICAL).apply {
                marginStart = pad
            }
            thumbFallback.cornerRadius = innerRadius
            thumb.outlineProvider = pillOutline
            thumb.clipToOutline = true
            if (!host.styleActivePill(thumb)) {
                thumbFallback.setColor(SLOT_SELECTED_FALLBACK)
                thumb.background = thumbFallback
            }
            val slotIconSize = minOf(entryIconSize, dp(SLOT_ICON_DP, density))
            slots.forEach { slot ->
                slot.container.layoutParams = (slot.container.layoutParams as LinearLayout.LayoutParams).apply {
                    width = slotWidth
                    height = innerHeight
                }
                slot.icon.layoutParams = (slot.icon.layoutParams as FrameLayout.LayoutParams).apply {
                    width = slotIconSize
                    height = slotIconSize
                }
                slot.container.contentDescription = slot.mode.contentDescription(context.resources)
            }
            styledOpen = null
            styledMode = null
            renderState(snapThumb = true)
        }.onFailure { DebugLog.w(TAG, "Cannot restyle headset ANC views", it) }
        sync()
    }

    fun sync(animateRowReveal: Boolean = false) {
        val row = row ?: return
        val strip = strip ?: return
        val dialog = dialog ?: return
        ensureLastInDialog(dialog)
        val modes = feature.anc?.modes ?: HeadsetAncMode.entries
        if (modes != laidOutModes) layoutModes(strip, modes)
        val available = feature.enabled &&
            feature.anc?.supported == true &&
            !expanded() &&
            needShowDialog() &&
            !inControlCenter() &&
            footerVisible()
        if (!available) {
            cancelFold()
            settleRow()
            setVisibility(row, false)
        } else if (animateRowReveal && row.visibility != View.VISIBLE) {
            revealRow(row)
        } else {
            setVisibility(row, true)
        }
        val stripVisible = available && (open || closing)
        if (stripVisible) alignBadgeForShow = true
        setVisibility(strip, stripVisible)
        labelOverlay?.let { setVisibility(it, stripVisible && currentFocusedMode() != null) }
        renderState()
    }

    /** Shows only [modes]' slots and resizes the strip to them. */
    private fun layoutModes(strip: FrameLayout, modes: List<HeadsetAncMode>) {
        laidOutModes = modes
        slots.forEach { slot -> slot.container.visibility = if (slot.mode in modes) View.VISIBLE else View.GONE }
        strip.layoutParams = strip.layoutParams.apply { width = stripWidthPx(strip.context) }
        styledMode = null
    }

    fun hide() {
        cancelEntryHold()
        alignBadgeForShow = false
        cancelFold()
        open = false
        dragging = false
        freeDrag = false
        dragMode = null
        entryDragActive = false
        strip?.let { setVisibility(it, false) }
        labelOverlay?.let { setVisibility(it, false) }
        settleRow()
        row?.let { setVisibility(it, false) }
    }

    fun showXOffset(motion: Any): Int {
        if (motion !== this.motion) return 0
        val strip = strip ?: return 0
        val row = row ?: return 0
        if (!row.isVisible || !strip.isVisible) return 0
        val left = runCatching {
            HostAccess.declaredMethod(motion.javaClass, "volumeShowLeft", accessible = true)?.invoke(motion) as? Boolean
        }.onFailure { DebugLog.d(TAG, "volumeShowLeft failed: $it") }.getOrNull() ?: return 0
        if (left) return 0
        val context = row.context
        val density = context.resources.displayMetrics.density
        val visibleNumber = (HostAccess.readDeclared(motion, "mVisibleNumber") as? Int ?: 1).coerceAtLeast(1)
        val nativeWidth = visibleNumber * host.columnWidth(context) +
            if (visibleNumber == 2) tempColumnMarginLeft(context) else 0
        val ancRowWidth = stripWidthPx(context) + dp(STRIP_ENTRY_GAP_DP, density) + host.buttonWidth(context)
        val appStripWidth = measureAppVolumeStripWidth()
        return HeadsetAncMode.additionalShowXOffset(ancRowWidth, nativeWidth, appStripWidth)
    }

    private fun buildRow(context: Context): RowLayout {
        val density = context.resources.displayMetrics.density
        val buttonHeight = host.buttonHeight(context)
        val row = RowLayout(context).apply {
            tag = MARKER
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            visibility = View.GONE
        }
        val strip = buildStrip(context, density, buttonHeight)
        val entry = buildEntry(context)
        row.addView(strip, LinearLayout.LayoutParams(
            stripWidthPx(context), buttonHeight
        ).apply { marginEnd = dp(STRIP_ENTRY_GAP_DP, density) })
        row.addView(entry, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, buttonHeight
        ))
        this.strip = strip
        this.entry = entry
        return row
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildStrip(context: Context, density: Float, buttonHeight: Int): FrameLayout {
        val wrapper = FrameLayout(context).apply {
            clipChildren = false
            visibility = View.GONE
            isClickable = true
        }
        val surface = View(context)
        wrapper.addView(surface, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val pad = dp(STRIP_PAD_DP, density)
        val innerHeight = (buttonHeight - pad * 2).coerceAtLeast(1)
        val slotWidth = dp(SLOT_WIDTH_DP, density)
        val fallback = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.TRANSPARENT)
        }
        val thumb = View(context).apply {
            visibility = View.INVISIBLE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        wrapper.addView(thumb, FrameLayout.LayoutParams(slotWidth, innerHeight, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            marginStart = pad
        })
        val items = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        HeadsetAncMode.entries.forEach { mode ->
            val iconDrawable = mode.icon.drawable(context).apply { setTint(INACTIVE_ICON) }
            val iconView = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(iconDrawable)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val slotView = FrameLayout(context).apply {
                isFocusable = true
                contentDescription = mode.contentDescription(context.resources)
                addView(iconView, FrameLayout.LayoutParams(
                    dp(SLOT_ICON_DP, density), dp(SLOT_ICON_DP, density), Gravity.CENTER
                ))
            }
            items.addView(slotView, LinearLayout.LayoutParams(slotWidth, innerHeight))
            slots.add(ModeSlot(mode, slotView, iconView, iconDrawable))
        }
        wrapper.addView(items, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        wrapper.setOnTouchListener { v, event -> handleStripTouch(v, event, touchSlop) }
        stripSurface = surface
        thumbView = thumb
        thumbFallback = fallback
        return wrapper
    }

    private fun handleStripTouch(view: View, event: MotionEvent, touchSlop: Int): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                view.parent?.requestDisallowInterceptTouchEvent(true)
                cancelTimeout()
                dragging = true
                freeDrag = false
                stripDownX = event.x
                val hit = hitTestSlot(event.x)
                val prev = feature.anc?.mode
                dragMode = hit
                if (hit != prev) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                renderState()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                cancelTimeout()
                // Below the slop this is still a tap: the thumb keeps gliding to the pressed slot.
                if (freeDrag || abs(event.x - stripDownX) > touchSlop) moveThumbToFinger(event.x)
                val hit = hitTestSlot(event.x, held = dragMode)
                if (hit != dragMode) {
                    dragMode = hit
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    renderState()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val chosen = dragMode
                dragging = false
                freeDrag = false
                dragMode = null
                view.parent?.requestDisallowInterceptTouchEvent(false)
                if (chosen != null) {
                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    feature.anc?.setMode(chosen)
                }
                renderState()
                rescheduleTimeout()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                freeDrag = false
                dragMode = null
                view.parent?.requestDisallowInterceptTouchEvent(false)
                renderState()
                rescheduleTimeout()
                return true
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildEntry(context: Context): FrameLayout {
        val frame = FrameLayout(context).apply { clipChildren = false }
        val button = LayoutInflater.from(context).inflate(host.ringerLayout, frame, false)
        val blur = requireNotNull(button.findViewById<View>(host.idBlur)) { "bg_blur" }
        val standard = requireNotNull(button.findViewById<View>(host.idStandard)) { "miui_standard_btn" }
        val icon = requireNotNull(standard.findViewById<ImageView>(host.idIcon)) { "icon" }
        val size = host.buttonIconSize(context)
        icon.layoutParams = icon.layoutParams.apply { width = size; height = size }
        HeadsetAncMode.entries.forEach { mode ->
            entryDrawables[mode] = mode.icon.drawable(context).apply { setTint(ENTRY_INACTIVE_ICON) }
        }
        icon.setImageDrawable(entryDrawables[HeadsetAncMode.ON])
        blur.contentDescription = HeadsetAncMode.entryLabel(context.resources)
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        blur.setOnTouchListener { v, event -> handleEntryTouch(v, event, touchSlop) }
        frame.addView(button, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))
        entryBlur = blur
        entryStandard = standard
        entryIcon = icon
        return frame
    }

    private fun handleEntryTouch(view: View, event: MotionEvent, touchSlop: Int): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                entryDownRawX = event.rawX
                entryDownRawY = event.rawY
                entryDragActive = false
                cancelEntryHold()
                if (!open) {
                    val hold = Runnable { startEntryHoldDrag(view, fromLongPress = true) }
                    entryHoldRunnable = hold
                    view.postDelayed(hold, ENTRY_HOLD_MS)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = entryDownRawX - event.rawX
                val dy = abs(event.rawY - entryDownRawY)
                if (!entryDragActive && !open && dx > touchSlop && dx > dy) {
                    cancelEntryHold()
                    startEntryHoldDrag(view, fromLongPress = false)
                }
                if (entryDragActive) {
                    cancelTimeout()
                    val strip = strip ?: return true
                    strip.getLocationOnScreen(screenLoc)
                    val localX = event.rawX - screenLoc[0]
                    val margin = dp(4f, strip.resources.displayMetrics.density).toFloat()
                    if (localX <= strip.width + margin) {
                        moveThumbToFinger(localX)
                        val hit = hitTestSlot(localX, held = dragMode)
                        if (hit != dragMode) {
                            dragMode = hit
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            renderState()
                        }
                    } else if (freeDrag || dragMode != feature.anc?.mode) {
                        freeDrag = false
                        dragMode = feature.anc?.mode
                        renderState()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                cancelEntryHold()
                if (entryDragActive) {
                    val chosen = dragMode
                    entryDragActive = false
                    dragging = false
                    freeDrag = false
                    dragMode = null
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                    if (chosen != null && chosen != feature.anc?.mode) {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        feature.anc?.setMode(chosen)
                    }
                    open = false
                    renderState()
                    foldStrip()
                    rescheduleTimeout()
                } else {
                    toggleOpen(view)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelEntryHold()
                if (entryDragActive) {
                    entryDragActive = false
                    dragging = false
                    freeDrag = false
                    dragMode = null
                    open = false
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                    renderState()
                    foldStrip()
                    rescheduleTimeout()
                }
                return true
            }
        }
        return false
    }

    private fun startEntryHoldDrag(view: View, fromLongPress: Boolean) {
        if (entryDragActive) return
        entryHoldRunnable = null
        entryDragActive = true
        view.parent?.requestDisallowInterceptTouchEvent(true)
        cancelTimeout()
        open = true
        closing = false
        dragging = true
        freeDrag = false
        dragMode = feature.anc?.mode ?: HeadsetAncMode.ON
        feature.anc?.requestRefresh()
        sync()
        expandStrip()
        view.performHapticFeedback(
            if (fromLongPress) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK
        )
    }

    private fun cancelEntryHold() {
        val pending = entryHoldRunnable ?: return
        entryBlur?.removeCallbacks(pending)
        entryHoldRunnable = null
    }

    private fun toggleOpen(view: View) {
        open = !open
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        if (open) {
            closing = false
            feature.anc?.requestRefresh()
            sync()
            expandStrip()
        } else {
            renderState()
            foldStrip()
        }
        rescheduleTimeout()
    }

    private fun moveThumbToFinger(localX: Float) {
        val strip = strip ?: return
        val density = strip.resources.displayMetrics.density
        val pad = dp(STRIP_PAD_DP, density).toFloat()
        val slotWidth = dp(SLOT_WIDTH_DP, density).toFloat()
        val targetX = (localX - pad - slotWidth / 2f).coerceIn(0f, slotWidth * laidOutModes.lastIndex)
        if (freeDrag) {
            thumbMotion.follow(targetX)
        } else {
            freeDrag = true
            glideThumb(targetX)
        }
        placeThumb()
    }

    private fun glideThumb(targetX: Float) {
        if (ValueAnimator.areAnimatorsEnabled()) thumbMotion.retarget(targetX) else thumbMotion.snap(targetX)
        row?.postInvalidateOnAnimation()
    }

    private fun placeThumb() {
        val thumb = thumbView ?: return
        val slotWidth = dp(SLOT_WIDTH_DP, thumb.resources.displayMetrics.density).toFloat()
        val x = thumbMotion.position.coerceIn(0f, slotWidth * laidOutModes.lastIndex)
        if (thumb.translationX != x) thumb.translationX = x
    }

    private fun advanceThumb(row: View) {
        if (thumbMotion.advance(AnimationUtils.currentAnimationTimeMillis())) row.postInvalidateOnAnimation()
        placeThumb()
    }

    /** [held] keeps its slot slightly past the edge, so a finger rolling on release cannot flip it. */
    private fun hitTestSlot(localX: Float, held: HeadsetAncMode? = null): HeadsetAncMode {
        val strip = strip ?: return HeadsetAncMode.ON
        val density = strip.resources.displayMetrics.density
        val pad = dp(STRIP_PAD_DP, density).toFloat()
        val slotWidth = dp(SLOT_WIDTH_DP, density).toFloat()
        val heldIndex = held?.let(laidOutModes::indexOf) ?: -1
        if (heldIndex >= 0) {
            val slack = dp(SLOT_HOLD_DP, density)
            val left = pad + slotWidth * heldIndex
            if (localX >= left - slack && localX <= left + slotWidth + slack) return laidOutModes[heldIndex]
        }
        val index = ((localX - pad) / slotWidth).toInt().coerceIn(0, laidOutModes.lastIndex)
        return laidOutModes[index]
    }

    private fun currentFocusedMode(): HeadsetAncMode? = if (dragging) dragMode else feature.anc?.mode

    private fun renderState(snapThumb: Boolean = false) {
        val blur = entryBlur ?: return
        val standard = entryStandard ?: return
        val active = feature.anc?.mode
        val focused = currentFocusedMode()
        val openChanged = styledOpen != open
        if (openChanged) {
            runCatching {
                host.styleButton(blur, standard, open)
                blur.isSelected = open
                styledOpen = open
            }.onFailure { DebugLog.w(TAG, "Cannot style headset ANC entry", it) }
        }
        val iconMode = focused ?: HeadsetAncMode.ON
        if (openChanged || styledMode != iconMode) {
            entryDrawables[iconMode]?.let { drawable ->
                drawable.setTint(if (open) ACTIVE_ICON else ENTRY_INACTIVE_ICON)
                entryIcon?.setImageDrawable(drawable)
            }
            styledMode = iconMode
        }
        val resources = blur.resources
        blur.contentDescription = if (active != null) {
            "${HeadsetAncMode.entryLabel(resources)}: ${active.contentDescription(resources)}"
        } else {
            HeadsetAncMode.entryLabel(resources)
        }
        slots.forEach { slot ->
            val isFocused = slot.mode == focused
            slot.iconDrawable.setTint(if (isFocused) ACTIVE_ICON else INACTIVE_ICON)
            slot.container.isSelected = isFocused
        }
        thumbView?.let { thumb ->
            val focusedIndex = focused?.let(laidOutModes::indexOf) ?: -1
            if (focusedIndex < 0) {
                thumb.visibility = View.INVISIBLE
            } else if (!freeDrag) {
                val targetX = dp(SLOT_WIDTH_DP, resources.displayMetrics.density) * focusedIndex.toFloat()
                val wasVisible = thumb.visibility == View.VISIBLE
                thumb.visibility = View.VISIBLE
                if (!snapThumb && wasVisible && strip?.isVisible == true) {
                    glideThumb(targetX)
                } else {
                    thumbMotion.snap(targetX)
                    placeThumb()
                }
            }
        }
        labelText?.let { textView ->
            if (focused != null) {
                val nextText = focused.label(resources)
                if (textView.text?.toString() != nextText) textView.text = nextText
            }
        }
        labelOverlay?.let { setVisibility(it, strip?.isVisible == true && focused != null) }
    }

    private fun expandStrip() {
        val strip = strip ?: return
        val startOffset = dp(24f, strip.resources.displayMetrics.density).toFloat()
        strip.animate().cancel()
        strip.translationX = startOffset
        strip.alpha = 0f
        strip.animate()
            .translationX(0f).alpha(1f)
            .setDuration(EXPAND_DURATION_MS)
            .setInterpolator(EASE)
            .start()
    }

    private fun foldStrip() {
        val strip = strip ?: return
        closing = true
        val endOffset = dp(24f, strip.resources.displayMetrics.density).toFloat()
        strip.animate().cancel()
        strip.animate()
            .translationX(endOffset).alpha(0f)
            .setDuration(FOLD_DURATION_MS)
            .setInterpolator(EASE)
            .withEndAction {
                if (closing) {
                    closing = false
                    settleStrip()
                    sync()
                }
            }
            .start()
    }

    private fun cancelFold() {
        closing = false
        settleStrip()
    }

    private fun settleStrip() {
        val strip = strip ?: return
        strip.animate().cancel()
        strip.translationX = 0f
        strip.alpha = 1f
    }

    private fun revealRow(row: View) {
        row.animate().cancel()
        row.alpha = 0f
        row.scaleX = REVEAL_START_SCALE
        row.scaleY = REVEAL_START_SCALE
        row.visibility = View.VISIBLE
        row.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(REVEAL_DURATION_MS)
            .setInterpolator(EASE)
            .start()
    }

    private fun settleRow() {
        val row = row ?: return
        row.animate().cancel()
        row.alpha = 1f
        row.scaleX = 1f
        row.scaleY = 1f
    }

    private fun follow(row: View) {
        val ringer = ringerLayout() ?: return
        val entry = entry ?: return
        val dndLayout = ringer.findViewById<View>(host.idDndLayout)
        val appVisible = findAppVolumeEntry()?.isVisible == true
        val lag = if (appVisible) ENTRY_LAG_AFTER_APP_NANOS else ENTRY_LAG_NANOS
        val stagger = lagged(dndLayout?.x ?: 0f, lag)
        if (ringer.parent === row.parent && ringer.width > 0 && entry.width > 0 && row.width > 0) {
            val ringerCenter = ringer.left + ringer.width / 2f
            val entryCenterInRow = entry.left + entry.width / 2f
            row.translationX = ringerCenter - (row.left + entryCenterInRow) + stagger.first
        }
        if (stagger.second) row.postInvalidateOnAnimation()
        var y = 0f
        val dialog = dialog
        val container = container
        if (dndLayout != null && dialog != null && container != null && dndLayout.translationY != 0f) {
            val center = topIn(container, dialog) + container.height / 2f
            val dndDistance = topIn(dndLayout, dialog) + dndLayout.height / 2f - center
            val rowDistance = row.top + row.height / 2f - center
            if (dndDistance > 1f) y += dndLayout.translationY * rowDistance / dndDistance
        }
        dndLayout?.findViewById<View>(host.idBlur)?.let { dnd ->
            y += dnd.translationY
            entry.scaleX = dnd.scaleX
            entry.scaleY = dnd.scaleY
        }
        row.translationY = y
        if (alignBadgeForShow || strip?.isVisible == true) {
            val temp = tempColumn?.takeIf { it.isVisible }
            val aboveTemp = temp != null &&
                (motion?.let { HostAccess.readDeclared(it, "mSuperVolumeShowAboveTemp") } as? Boolean == true)
            val anchor = if (aboveTemp) temp else mainColumn
            anchor?.let(::alignNativeBadge)
        }
        placeFloatingLabel()
        val footer = ringer.isVisible
        if (footer != lastFooter) {
            lastFooter = footer
            sync()
        }
    }

    /** Places the floating mode label directly above the active sliding thumb, following its X smoothly. */
    private fun placeFloatingLabel() {
        val overlay = labelOverlay ?: return
        val label = labelText ?: return
        val strip = strip ?: return
        if (!overlay.isVisible || !strip.isVisible || label.width == 0 || strip.width == 0) return
        val anchor = thumbView?.takeIf { it.visibility == View.VISIBLE && it.width > 0 } ?: strip
        mapTopEdge(anchor, overlay)
        val thumbCenterX = (mappedPoints[0] + mappedPoints[2]) / 2f
        mapTopEdge(strip, overlay)
        val stripLeft = mappedPoints[0]
        val stripRight = mappedPoints[2]
        val stripTop = mappedPoints[1]
        val gap = dp(LABEL_GAP_DP, overlay.resources.displayMetrics.density).toFloat()
        val minCenter = stripLeft + label.width / 2f
        val maxCenter = (stripRight - label.width / 2f).coerceAtLeast(minCenter)
        val clampedCenter = thumbCenterX.coerceIn(minCenter, maxCenter)
        label.translationX = clampedCenter - label.width / 2f - label.left
        label.translationY = stripTop - gap - label.height - label.top
        label.alpha = strip.alpha
    }

    /** Show/hide positions the native badge from dialog X, assuming no ANC strip widens the dialog. */
    private fun alignNativeBadge(column: View) {
        val badge = nativeBadge ?: return
        val parent = badge.parent as? View ?: return
        if (badge.visibility != View.VISIBLE || badge.width == 0 || column.width == 0) return
        mapTopEdge(column, parent)
        val target = (mappedPoints[0] + mappedPoints[2]) / 2f - badge.width / 2f - badge.left
        if (abs(target - badge.translationX) > 0.25f) badge.translationX = target
    }

    private fun mapTopEdge(source: View, destination: View) {
        mappedPoints[0] = 0f
        mappedPoints[1] = 0f
        mappedPoints[2] = source.width.toFloat()
        mappedPoints[3] = 0f
        transformMatrix.reset()
        source.transformMatrixToGlobal(transformMatrix)
        destination.transformMatrixToLocal(transformMatrix)
        transformMatrix.mapPoints(mappedPoints)
    }

    private fun lagged(value: Float, lagNanos: Long): Pair<Float, Boolean> {
        val now = System.nanoTime()
        staggerHead = (staggerHead + 1) % STAGGER_SAMPLES
        staggerTimes[staggerHead] = now
        staggerValues[staggerHead] = value
        if (staggerCount < STAGGER_SAMPLES) staggerCount++
        var result = staggerValues[(staggerHead - staggerCount + 1 + STAGGER_SAMPLES) % STAGGER_SAMPLES]
        for (step in 0 until staggerCount) {
            val index = (staggerHead - step + STAGGER_SAMPLES) % STAGGER_SAMPLES
            if (now - staggerTimes[index] >= lagNanos) {
                result = staggerValues[index]
                break
            }
        }
        return result to (result != value)
    }

    private fun ensureLastInDialog(dialog: ViewGroup) {
        val row = row ?: return
        val rowIndex = dialog.indexOfChild(row)
        val appEntry = findAppVolumeEntry() ?: return
        val appIndex = dialog.indexOfChild(appEntry)
        if (rowIndex in 0 until appIndex) {
            dialog.removeView(row)
            dialog.addView(row)
        }
    }

    private fun findAppVolumeEntry(): View? {
        val dialog = dialog ?: return null
        for (i in 0 until dialog.childCount) {
            val child = dialog.getChildAt(i)
            if (child.tag == AppVolumePanel.MARKER) return child
        }
        return null
    }

    private fun measureAppVolumeStripWidth(): Int {
        val container = container ?: return 0
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child.tag != AppVolumePanel.MARKER || !child.isVisible) continue
            if (child.width > 0) return child.width
            if (child is ViewGroup) {
                var sum = 0
                for (j in 0 until child.childCount) {
                    val col = child.getChildAt(j)
                    if (!col.isVisible) continue
                    val lp = col.layoutParams as? ViewGroup.MarginLayoutParams
                    val w = if (col.width > 0) col.width else host.columnWidth(container.context)
                    sum += w + (lp?.marginStart ?: 0) + (lp?.marginEnd ?: 0)
                }
                return sum
            }
        }
        return 0
    }

    private fun topIn(view: View, ancestor: View): Float {
        var top = 0f
        var current: View? = view
        while (current != null && current !== ancestor) {
            top += current.top
            current = current.parent as? View
        }
        return top
    }

    private fun stripWidthPx(context: Context): Int {
        val density = context.resources.displayMetrics.density
        return dp(SLOT_WIDTH_DP * laidOutModes.size + STRIP_PAD_DP * 2f, density)
    }

    private fun ringerGap(): Int {
        val ringer = ringerLayout() ?: return 0
        return ringer.findViewById<View>(host.idDivider)?.layoutParams?.height?.coerceAtLeast(0) ?: 0
    }

    private fun tempColumnMarginLeft(context: Context): Int = runCatching {
        val resClass = context.classLoader.loadClass("com.android.systemui.miui.volume.MiuiVolumeDialogRes")
        val method = HostAccess.requirePublicMethod(resClass, "getTempColumnContainerMarginLeft", Context::class.java, accessible = false)
        method.invoke(null, context) as? Int ?: 0
    }.onFailure { DebugLog.d(TAG, "getTempColumnContainerMarginLeft failed: $it") }.getOrDefault(0)

    private fun cancelTimeout() {
        runCatching {
            (HostAccess.readDeclared(controller, "mHandler") as? Handler)?.removeMessages(MSG_DISMISS)
        }.onFailure { DebugLog.w(TAG, "Cannot cancel volume dialog timeout", it) }
    }

    private fun rescheduleTimeout() {
        runCatching {
            HostAccess.declaredMethod(controller.javaClass, "rescheduleTimeoutH", accessible = true)?.invoke(controller)
        }.onFailure { DebugLog.w(TAG, "Cannot reschedule volume dialog timeout", it) }
    }

    private fun ringerLayout() = HostAccess.readDeclared(controller, "mRingerModeLayout") as? View
    private fun footerVisible() = ringerLayout()?.visibility == View.VISIBLE
    private fun expanded() = HostAccess.readDeclared(controller, "mExpanded") as? Boolean ?: true
    private fun needShowDialog() = HostAccess.readDeclared(controller, "mNeedShowDialog") as? Boolean ?: false
    private fun inControlCenter() = HostAccess.readDeclared(controller, "isControlCenterPanel") as? Boolean ?: true

    private fun setVisibility(view: View, visible: Boolean) {
        val next = if (visible) View.VISIBLE else View.GONE
        if (view.visibility != next) view.visibility = next
    }

    private fun dp(value: Float, density: Float): Int = (value * density + 0.5f).toInt()

    private inner class RowLayout(context: Context) : LinearLayout(context) {
        private val preDraw = ViewTreeObserver.OnPreDrawListener {
            HookFailurePolicy.open(TAG, "follow volume panel", Unit) {
                advanceThumb(this)
                follow(this)
            }
            true
        }
        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            viewTreeObserver.addOnPreDrawListener(preDraw)
        }
        override fun onDetachedFromWindow() {
            viewTreeObserver.removeOnPreDrawListener(preDraw)
            super.onDetachedFromWindow()
        }
    }

    companion object {
        private const val TAG = "HeadsetAnc"
        const val MARKER = "hypertweak.headsetAnc"
        private const val MSG_DISMISS = 2
        private const val ENTRY_INACTIVE_ICON = 0xFFFFFFFF.toInt()
        private const val INACTIVE_ICON = 0xD9FFFFFF.toInt()
        private const val ACTIVE_ICON = 0xFF3482FF.toInt()
        private const val LABEL_TEXT_COLOR = 0xFFFFFFFF.toInt()
        private const val LABEL_SHADOW_COLOR = 0x66000000
        private const val SLOT_SELECTED_FALLBACK = 0x38FFFFFF
        // Four equal 48dp icon slots + 3dp padding each side = 198dp total width, 40dp height.
        private const val SLOT_WIDTH_DP = 48f
        private const val SLOT_ICON_DP = 24f
        private const val SLOT_HOLD_DP = 6f
        private const val STRIP_PAD_DP = 3f
        private const val STRIP_ENTRY_GAP_DP = 8f
        private const val LABEL_SP = 12f
        private const val LABEL_GAP_DP = 6f
        private const val ENTRY_HOLD_MS = 220L
        private const val ENTRY_LAG_NANOS = 20_000_000L
        private const val ENTRY_LAG_AFTER_APP_NANOS = 40_000_000L
        private const val STAGGER_SAMPLES = 16
        private const val REVEAL_DURATION_MS = 180L
        private const val REVEAL_START_SCALE = 0.85f
        private const val EXPAND_DURATION_MS = 260L
        private const val FOLD_DURATION_MS = 200L
        private val EASE = PathInterpolator(0.2f, 0f, 0f, 1f)

        fun removeStale(parent: ViewGroup) {
            (parent.childCount - 1 downTo 0).map(parent::getChildAt).filter { it.tag == MARKER }.forEach(parent::removeView)
        }
    }
}
