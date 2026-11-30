package com.takekazex.hypertweak.hook.rules.systemui.icon

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.takekazex.hypertweak.hook.base.BaseHooker
import com.takekazex.hypertweak.util.platform.ResourceLookup
import com.takekazex.hypertweak.util.logging.DebugLog
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * Start/end layout margins of the standalone type label (`mobile_type_single`).
 *
 * Its parent is the host's `MobileSignalAnimatorContainer` (a LinearLayout), so negative margins
 * pull the label towards its neighbours. The host's binder never writes this view's margins, so
 * applying them after `bind` and on host recovery is enough; the originals are restored on retire.
 */
internal class NativeTypeMargins(owner: BaseHooker) : IconRenderComponent(owner) {
    private class Saved(val start: Int, val end: Int)

    private val saved = WeakHashMap<TextView, Saved>()
    private var startDp = 0f
    private var endDp = 0f
    private var typeId = 0

    private val active get() = startDp != 0f || endDp != 0f

    fun install(startDp: Float, endDp: Float) {
        this.startDp = startDp; this.endDp = endDp
        if (!active) return
        val binder = BINDER_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, BINDER_CLASS, "not found on host")
            return
        }
        val bind = binder.declaredMethods.singleOrNull { it.name == "bind" && it.parameterTypes.size == 4 &&
            it.parameterTypes[0] == ViewGroup::class.java } ?: run {
            DebugLog.hookSkipped(TAG, "$BINDER_CLASS#bind", "method not found")
            return
        }
        deoptimize(bind)
        bind.observe {
            after { param -> guarded { (param.args.firstOrNull() as? ViewGroup)?.let { recover(listOf(it)) } } }
        }
    }

    /** Applies the margins to every type label under [views]. */
    fun recover(views: List<View>) = guarded {
        if (!active) return@guarded
        views.forEach(::visit)
    }

    fun retire() {
        startDp = 0f; endDp = 0f
        saved.entries.toList().forEach { (view, original) -> setMargins(view, original.start, original.end) }
        saved.clear()
    }

    private fun visit(view: View) {
        if (view is TextView && view.id != View.NO_ID && view.id == typeId(view)) apply(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) visit(view.getChildAt(index))
    }

    private fun typeId(view: View): Int {
        if (typeId == 0) typeId = ResourceLookup.identifier(view.resources, "mobile_type_single", "id",
            "com.android.systemui")
        return typeId
    }

    private fun apply(view: TextView) {
        val params = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val original = saved.getOrPut(view) { Saved(params.marginStart, params.marginEnd) }
        val density = view.resources.displayMetrics.density
        setMargins(view, original.start + (startDp * density).roundToInt(),
            original.end + (endDp * density).roundToInt())
    }

    private fun setMargins(view: TextView, start: Int, end: Int) {
        val params = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (params.marginStart == start && params.marginEnd == end) return
        params.marginStart = start
        params.marginEnd = end
        view.layoutParams = params
    }

    private fun guarded(action: () -> Unit) {
        runCatching(action).onFailure { DebugLog.w(TAG, "type label margins failed", it) }
    }

    private companion object {
        const val TAG = "IconTuner"
        const val BINDER_CLASS = "com.android.systemui.statusbar.pipeline.mobile.ui.binder.MiuiMobileIconBinder"
    }
}
