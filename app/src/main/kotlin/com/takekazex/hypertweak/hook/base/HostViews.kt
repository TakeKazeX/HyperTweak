package com.takekazex.hypertweak.hook.base

import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector

/**
 * The views that already exist in this process's windows, for adopting living hosts when a switch
 * turns on or a new generation hot-reloads. Main thread only.
 */
internal object HostViews {
    /** Window root views, in `WindowManagerGlobal` order. */
    fun roots(): List<View> = WindowInspector.getGlobalWindowViews()

    /** Every view under every window root, parents before children. */
    fun all(): List<View> = ArrayList<View>().also { out -> roots().forEach { collect(it, out) } }

    /** [root] and all its descendants, parents before children. */
    fun tree(root: View): List<View> = ArrayList<View>().also { collect(root, it) }

    /** Every window view that is an instance of [type]. */
    fun find(type: Class<*>): List<View> = all().filter(type::isInstance)

    private fun collect(view: View, out: MutableList<View>) {
        out += view
        if (view is ViewGroup) for (index in 0 until view.childCount) collect(view.getChildAt(index), out)
    }
}
