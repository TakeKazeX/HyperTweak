package com.takekazex.hypertweak.hook.rules.systemui.icon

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
 * Margins are view padding: the host never pads `StatusBarIconView`, and every hand-over reads the
 * drawable through `imageMatrix` plus padding, so the motion geometry stays exact. IconManager pins
 * the holder's height to `status_bar_icon_height` and re-creates that layout on dimension changes;
 * an enlarged icon instead reports its own height from `onMeasure`, which `StatusIconContainer`
 * centres by measured height.
 */
internal class StackedHolderLayout(owner: BaseHooker, private val slot: String) : IconRenderComponent(owner) {
    private class Saved(val start: Int, val end: Int)

    private val holders = WeakHashMap<ImageView, Saved>()
    private var active = false
    private var startDp = 0f
    private var endDp = 0f
    private var setMeasured: Method? = null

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
            before { param -> guarded { (param.thisObject as? ImageView)?.takeIf(::owned)?.let(::pad) } }
            after { param -> guarded { (param.thisObject as? ImageView)?.takeIf(::owned)?.let(::fitHeight) } }
        }
    }

    /** Applies new margins to every holder seen so far; the next measure re-pads each one. */
    fun update(active: Boolean, startDp: Float, endDp: Float) {
        val changed = this.active != active || this.startDp != startDp || this.endDp != endDp
        this.active = active; this.startDp = startDp; this.endDp = endDp
        if (!changed) return
        holders.keys.toList().forEach { view ->
            if (!active) restore(view)
            view.requestLayout()
        }
    }

    fun retire() {
        active = false
        holders.keys.toList().forEach { restore(it); it.requestLayout() }
        holders.clear()
    }

    private fun owned(view: ImageView): Boolean = HostAccess.read(view, "mSlot") == slot

    private fun pad(view: ImageView) {
        if (!active) { restore(view); return }
        val saved = holders.getOrPut(view) { Saved(view.paddingStart, view.paddingEnd) }
        val density = view.resources.displayMetrics.density
        val start = saved.start + (startDp * density).roundToInt()
        val end = saved.end + (endDp * density).roundToInt()
        if (view.paddingStart != start || view.paddingEnd != end) {
            view.setPaddingRelative(start, view.paddingTop, end, view.paddingBottom)
        }
    }

    private fun fitHeight(view: ImageView) {
        if (!active) return
        val drawable = view.drawable ?: return
        val height = drawable.intrinsicHeight + view.paddingTop + view.paddingBottom
        if (height > view.measuredHeight) setMeasured?.invoke(view, view.measuredWidth, height)
    }

    private fun restore(view: ImageView) {
        val saved = holders.remove(view) ?: return
        view.setPaddingRelative(saved.start, view.paddingTop, saved.end, view.paddingBottom)
    }

    private fun guarded(action: () -> Unit) {
        runCatching(action).onFailure { DebugLog.w(TAG, "stacked holder layout failed", it) }
    }

    private companion object {
        const val TAG = "IconTuner"
    }
}
