package com.takekazex.hypertweak.hook.rules.systemui.icon

import android.graphics.Matrix
import android.view.View
import android.widget.ImageView
import com.takekazex.hypertweak.hook.base.BaseHooker
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Method
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * Box of the stacked signal holder in every icon manager.
 *
 * Margins must not be view padding: `MiuiStatusIconContainer` reserves `paddingStart + paddingEnd +
 * width` per child, but `ImageView` already measures padding into `width`, so a start margin would
 * also open the same gap after the icon. The holder instead measures `intrinsic + start + end`
 * wide with zero horizontal padding and draws its drawable through a whole-pixel `MATRIX`
 * translate. Every hand-over maps the drawable through `imageMatrix` plus padding, so motion
 * geometry stays exact. The host's `set()` re-applies `FIT_CENTER` to fixed-space icons; that
 * forces a relayout, so the measure hook restores the matrix before the next draw.
 *
 * IconManager pins the holder's height to `status_bar_icon_height` and re-creates that layout on
 * dimension changes; an enlarged icon instead reports its own height from `onMeasure`, which
 * `StatusIconContainer` centres by measured height.
 */
internal class StackedHolderLayout(owner: BaseHooker, private val slot: String) : IconRenderComponent(owner) {
    private class Saved(val start: Int, val end: Int, val scaleType: ImageView.ScaleType, val translationY: Float)

    private val holders = WeakHashMap<ImageView, Saved>()
    private var active = false
    private var startDp = 0f
    private var endDp = 0f
    private var verticalOffsetDp = 0f
    private var setMeasured: Method? = null
    private val offset = Matrix()

    fun install() {
        val type = "com.android.systemui.statusbar.StatusBarIconView".toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, "StatusBarIconView", "class not found")
            return
        }
        val measure = HostAccess.declaredMethod(type, "onMeasure", Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!, accessible = true) ?: run {
            DebugLog.hookSkipped(TAG, "StatusBarIconView#onMeasure", "method not found")
            return
        }
        setMeasured = runCatching {
            View::class.java.getDeclaredMethod("setMeasuredDimension", Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType).apply { isAccessible = true }
        }.getOrNull()
        measure.observe {
            before { param -> guarded { (param.thisObject as? ImageView)?.takeIf(::owned)?.let(::prepare) } }
            after { param -> guarded { (param.thisObject as? ImageView)?.takeIf(::owned)?.let(::fit) } }
        }
    }

    /** Applies new margins and vertical offset to every holder seen so far; the next measure re-fits each one. */
    fun update(active: Boolean, startDp: Float, endDp: Float, verticalOffsetDp: Float = 0f) {
        val changed = this.active != active || this.startDp != startDp || this.endDp != endDp ||
            this.verticalOffsetDp != verticalOffsetDp
        this.active = active; this.startDp = startDp; this.endDp = endDp
        this.verticalOffsetDp = verticalOffsetDp
        if (!changed) return
        holders.keys.toList().forEach { view ->
            if (!active) restore(view) else applyVerticalOffset(view)
            view.requestLayout()
        }
    }

    fun retire() {
        active = false
        holders.keys.toList().forEach { restore(it); it.requestLayout() }
        holders.clear()
    }

    private fun owned(view: ImageView): Boolean = HostAccess.read(view, "mSlot") == slot

    /** Before the host measures: drops horizontal padding the container would count twice. */
    private fun prepare(view: ImageView) {
        // Without setMeasuredDimension the holder could not widen to fit the offset drawable.
        if (!active || setMeasured == null) { restore(view); return }
        if (view !in holders) holders[view] = Saved(view.paddingStart, view.paddingEnd, view.scaleType, view.translationY)
        applyVerticalOffset(view)
        if (view.paddingStart != 0 || view.paddingEnd != 0) {
            view.setPaddingRelative(0, view.paddingTop, 0, view.paddingBottom)
        }
        if (view.scaleType != ImageView.ScaleType.MATRIX) view.scaleType = ImageView.ScaleType.MATRIX
    }

    private fun fit(view: ImageView) {
        if (!active || view !in holders) return
        val drawable = view.drawable ?: return
        val density = view.resources.displayMetrics.density
        val start = (startDp * density).roundToInt()
        val end = (endDp * density).roundToInt()
        val width = drawable.intrinsicWidth + start + end
        val height = maxOf(view.measuredHeight, drawable.intrinsicHeight + view.paddingTop + view.paddingBottom)
        if (width != view.measuredWidth || height != view.measuredHeight) {
            setMeasured?.invoke(view, width, height)
        }
        val left = if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) end else start
        val top = ((height - view.paddingTop - view.paddingBottom - drawable.intrinsicHeight) / 2f).roundToInt()
        offset.setTranslate(left.toFloat(), top.toFloat())
        if (view.imageMatrix != offset) view.imageMatrix = offset
    }

    private fun applyVerticalOffset(view: ImageView) {
        val saved = holders[view] ?: return
        val target = saved.translationY + (verticalOffsetDp * view.resources.displayMetrics.density).roundToInt()
        if (view.translationY != target) view.translationY = target
    }

    private fun restore(view: ImageView) {
        val saved = holders.remove(view) ?: return
        view.setPaddingRelative(saved.start, view.paddingTop, saved.end, view.paddingBottom)
        view.imageMatrix = null
        view.scaleType = saved.scaleType
        if (view.translationY != saved.translationY) view.translationY = saved.translationY
    }

    private fun guarded(action: () -> Unit) {
        runCatching(action).onFailure { DebugLog.w(TAG, "stacked holder layout failed", it) }
    }

    private companion object {
        const val TAG = "IconTuner"
    }
}
