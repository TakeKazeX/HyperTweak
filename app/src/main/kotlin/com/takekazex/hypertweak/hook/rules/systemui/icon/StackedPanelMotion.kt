package com.takekazex.hypertweak.hook.rules.systemui.icon

import android.graphics.Picture
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import androidx.core.view.isVisible
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.rules.systemui.icon.duo.SignalRowMotion
import com.takekazex.hypertweak.presentation.icon.duo.DuoSignalRow
import com.takekazex.hypertweak.presentation.icon.duo.SignalBarMorph
import com.takekazex.hypertweak.util.logging.DebugLog
import java.util.IdentityHashMap
import kotlin.math.abs

/** Uses the same per-SIM overlay as Duo while retaining the normal host icon-controller slot. */
internal class StackedPanelMotion(private val callback: Any) {
    private var expandedRow: View? = null
    private var fakeRow: View? = null
    private var sourceView: ImageView? = null
    private var statusContainer: View? = null
    private val motions = HashMap<Int, SignalRowMotion>()
    private val targets = HashMap<Int, View>()
    private val masked = IdentityHashMap<View, Float>()
    private var root: ViewGroup? = null
    private var observer: ViewTreeObserver? = null
    private var visible = false
    private var progress = 0f
    private var rows: List<DuoSignalRow> = emptyList()
    private var picture: Picture? = null
    private var barMorphs: List<SignalBarMorph> = emptyList()
    private var splitFraction: Float? = null
    /** Horizontal fractions of the home holder drawn by [picture]; null when it fills the holder. */
    private var barsSpan: ClosedFloatingPointRange<Float>? = null
    /** Per-row label boxes (fractions of the holder); labels without a carrier type fade in place. */
    private var labelBounds: List<RectF?> = emptyList()
    private val fades = HashMap<Int, LabelFadeLayer>()
    private val crop = RectF()
    private val sourceBounds = RectF()
    private val detachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = Unit
        override fun onViewDetachedFromWindow(view: View) { clear() }
    }
    private val listener = ViewTreeObserver.OnPreDrawListener {
        runCatching { render() }.onFailure { clear() }
        true
    }

    fun update(nextRows: List<DuoSignalRow>, commands: Picture?, fraction: Float?, showing: Boolean?, stackedSplitFraction: Float?,
               morphs: List<SignalBarMorph> = emptyList(), span: ClosedFloatingPointRange<Float>? = null,
               labels: List<RectF?> = emptyList()) {
        labelBounds = labels
        rows = nextRows; picture = commands; splitFraction = stackedSplitFraction; barMorphs = morphs
        barsSpan = span?.takeIf { it.start.isFinite() && it.endInclusive.isFinite() && it.start >= 0f &&
            it.endInclusive <= 1f && it.start < it.endInclusive }
        fraction?.takeIf { it.isFinite() }?.let { progress = it.coerceIn(0f, 1f); if (it > 0f) visible = true }
        showing?.let { visible = it }
        if (!visible || progress <= 0f || progress >= 1f || picture == null || rows.isEmpty()) { clear(); return }
        val owner = read(callback, "this\$0") ?: run { clear(); return }
        val lazyHeader = read(owner, "headerController") ?: run { clear(); return }
        val header = HostAccess.publicMethod(lazyHeader.javaClass, "get", accessible = false)?.invoke(lazyHeader) ?: run { clear(); return }
        val expanded = read(header, "controlCenterStatusBar") as? View ?: run { clear(); return }
        val nextRoot = expanded.rootView as? ViewGroup ?: run { clear(); return }
        if (root !== nextRoot || observer?.isAlive != true) {
            clear()
            root = nextRoot
            nextRoot.addOnAttachStateChangeListener(detachListener)
            observer = nextRoot.viewTreeObserver.also { it.addOnPreDrawListener(listener) }
        }
        expandedRow = expanded
        fakeRow = (read(header, "controlCenterFakeStatusBar") ?: read(header, "fakeStatusBar")) as? View
        render()
    }

    private fun render() {
        val host = root ?: run { clear(); return }
        val commands = picture ?: run { clearLayers(); return }
        val split = splitFraction?.takeIf { it.isFinite() && it > 0f && it < 1f }
            ?: run { clearLayers(); return }
        if (!host.isAttachedToWindow) { clear(); return }
        val owner = read(callback, "this\$0") ?: run { clear(); return }
        val real = read(owner, "realSystemIcons") as? View ?: run { clear(); return }
        val source = sourceView?.takeIf { it.isAttachedToWindow && isUnder(it, real) }
            ?: (find(real) { read(it, "mSlot") == "hypertweak_stacked_mobile_icon" } as? ImageView)
                ?.also { sourceView = it }
            ?: run { sourceView = null; clearLayers(); return }
        if (source.width <= 0 || source.height <= 0 || !source.isVisible) { clearLayers(); return }
        val expanded = expandedRow?.takeIf { it.isAttachedToWindow }
            ?: run { clearLayers(); return }
        val container = statusContainer?.takeIf { it.isAttachedToWindow && isUnder(it, expanded) }
            ?: find(expanded) { it.javaClass.name.endsWith(".MiuiStatusIconContainer") }
                ?.also { statusContainer = it }
            ?: run { statusContainer = null; clearLayers(); return }
        // Only carrier rows need per-SIM travel. Without those endpoints the host already
        // translates/crossfades the complete stacked slot in its fake and expanded rows.
        // Native per-SIM holders are GONE while stacking is enabled, even if their children
        // retain stale positive dimensions; they must never become hand-over targets.
        val endpoints = rows.map { row ->
            HandoverCoordinator.signalTarget(container, row.subId)
        }
        if (endpoints.any { it == null }) { clearLayers(); return }
        val drawable = source.drawable ?: run { clearLayers(); return }
        val appearance = fakeRow?.takeIf { it.isAttachedToWindow } ?: run { clearLayers(); return }
        var allReady = true
        var allPrepared = true
        val used = rows.map { it.subId }.toSet()
        motions.keys.toList().filter { it !in used }.forEach(::release)
        rows.forEachIndexed { index, row ->
            val target = endpoints[index] ?: return@forEachIndexed
            if (targets[row.subId] !== target) {
                release(row.subId)
                val carrier = HandoverCoordinator.signalTarget(container, row.subId)
                if (carrier != null && !HandoverCoordinator.acquire(carrier, this)) {
                    allReady = false; allPrepared = false; return@forEachIndexed
                }
                targets[row.subId] = target
            }
            val top = if (rows.size > 1 && index == 1) split else 0f
            val bottom = if (rows.size > 1 && index == 0) split else 1f
            crop.set(0f, top * commands.height, commands.width.toFloat(), bottom * commands.height)
            sourceBounds.set(drawable.bounds)
            source.imageMatrix.mapRect(sourceBounds)
            sourceBounds.offset(source.paddingLeft.toFloat(), source.paddingTop.toFloat())
            barsSpan?.let { span ->
                // Labels share the holder: only the bars region is the morph source.
                val left = sourceBounds.left
                val width = sourceBounds.width()
                sourceBounds.left = left + width * span.start
                sourceBounds.right = left + width * span.endInclusive
            }
            val height = sourceBounds.height()
            val originY = sourceBounds.top
            sourceBounds.top = originY + height * top
            sourceBounds.bottom = originY + height * bottom
            // Replay this SIM's region of the bound home icon. mDrawableColor is not the
            // module bitmap's actual ImageView filter, so reconstructing a tint here is lossy.
            val motion = motions.getOrPut(row.subId) { SignalRowMotion() }
            val ready = motion.update(host, source,
                sourceBounds, target, commands, crop, color = 0, progress = progress,
                sourceGlyph = source, sourceAppearanceAlpha = if (barMorphs.getOrNull(index) == null) appearance.alpha else null, barMorph = barMorphs.getOrNull(index))
            allReady = allReady && ready
            allPrepared = allPrepared && motion.hasFrame
        }
        completeFrame(allPrepared, allReady)
        updateFades(host, container, source, allPrepared && allReady)
    }

    /**
     * Once the control-center copies are masked, a label whose SIM has no carrier type label would
     * vanish at once; keep it at home and blur/fade it with the drag. Labels with a destination
     * travel through the carrier hand-over instead.
     */
    private fun updateFades(host: ViewGroup, container: View, source: ImageView, masked: Boolean) {
        val wanted = if (!masked) emptySet() else rows.indices.filterTo(HashSet()) { index ->
            val label = labelBounds.getOrNull(index) ?: return@filterTo false
            val target = HandoverCoordinator.networkTarget(container, false, rows[index].subId)
            if (target != null && target.isVisible) return@filterTo false
            fades.getOrPut(index) { LabelFadeLayer() }.update(host, source, label, progress)
        }
        fades.keys.filterNot { it in wanted }.forEach { fades.remove(it)?.clear() }
    }

    private fun completeFrame(allPrepared: Boolean, allReady: Boolean) {
        if (!allPrepared) { clearLayers(); return }
        if (allReady) {
            // Only duplicate status-slot images are hidden. The home source remains available for
            // coordinate measurement; carrier targets belong to their row overlays.
            val copies = listOfNotNull(expandedRow, fakeRow).flatMap { row ->
                collect(row) { read(it, "mSlot") == "hypertweak_stacked_mobile_icon" }
            }
            masked.keys.toList().filter { it !in copies }.forEach { view ->
                val alpha = masked.remove(view)
                if (alpha != null && abs(view.alpha) < .001f) HandoverCoordinator.alpha(view, alpha)
            }
            copies.forEach { view ->
                if (!masked.containsKey(view) || abs(view.alpha) > .001f) masked[view] = view.alpha
                HandoverCoordinator.alpha(view, 0f)
            }
        } else {
            // Keep submitted layers/leases alive until draw() can mark the first frame ready.
            // Pending is not rejection: removing that overlay here prevents readiness forever.
            restoreMasks()
        }
    }

    private fun release(subId: Int) {
        try { motions.remove(subId)?.clear() }
        finally { targets.remove(subId)?.let { HandoverCoordinator.release(it, this) } }
    }
    private fun restoreMasks() {
        val previous = masked.entries.map { it.key to it.value }
        masked.clear()
        previous.forEach { (view, alpha) ->
            runCatching { if (abs(view.alpha) < .001f) HandoverCoordinator.alpha(view, alpha) }
                .onFailure { DebugLog.w("IconPanel", "stacked copy alpha restore failed", it) }
        }
    }
    private fun clearLayers() {
        fades.values.forEach { it.clear() }; fades.clear()
        (motions.keys + targets.keys).toSet().forEach { subId ->
            runCatching { release(subId) }.onFailure { DebugLog.w("IconPanel", "stacked endpoint release failed", it) }
        }
        restoreMasks()
    }
    fun clear() {
        clearLayers()
        observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(listener)
        root?.removeOnAttachStateChangeListener(detachListener)
        observer = null; root = null; expandedRow = null; fakeRow = null
        sourceView = null; statusContainer = null
    }
    private fun read(owner: Any, name: String): Any? = HostAccess.read(owner, name)
    private fun find(view: View, predicate: (View) -> Boolean): View? {
        if (predicate(view)) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i), predicate)?.let { return it }
        return null
    }
    private fun isUnder(view: View, ancestor: View): Boolean {
        var current: View? = view
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent as? View
        }
        return false
    }
    private fun collect(view: View, predicate: (View) -> Boolean): List<View> = buildList {
        if (predicate(view)) add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) addAll(collect(view.getChildAt(i), predicate))
    }
}
