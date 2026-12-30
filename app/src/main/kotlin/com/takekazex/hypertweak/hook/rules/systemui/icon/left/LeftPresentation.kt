package com.takekazex.hypertweak.hook.rules.systemui.icon.left

import com.takekazex.hypertweak.settings.contract.IconSlotPolicy
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.takekazex.hypertweak.hook.rules.systemui.icon.HandoverCoordinator
import com.takekazex.hypertweak.util.ignoreFailure
import com.takekazex.hypertweak.util.logging.DebugLog

/** Owns the borrowed host tree and clone presentation; the parent sequences hook lifecycle. */
internal class LeftPresentation(private val host: Host, private val cloner: LeftIconCloner) {
    interface Host {
        val activeSlots: Set<String>
        fun cancelSlot(slot: String)
        fun slotOf(view: View): String?
        /** The container or its clones changed visibility; the lockscreen carrier swap follows. */
        fun presentationApplied(state: LeftState)
        fun releaseCarrierSwap(state: LeftState)
        val clock: LeftHostClock
    }
    private companion object {
        const val TAG = "IconTuner"
        const val CONTAINER_TAG = "hypertweak_left_container"
        const val WRAPPER_TAG = "hypertweak_keyguard_left_wrapper"
    }
    private fun ensureContainer(state: LeftState): LinearLayout? {
        state.leftContainer?.let { return it }
        if (state.isKeyguard) ensureKeyguardAnchorWrapper(state) ?: return null
        val left = LinearLayout(state.leftHost.context)
        left.orientation = LinearLayout.HORIZONTAL
        // The container's OWN gravity aligns its children vertically. This must be
        // CENTER_VERTICAL: LinearLayout defaults to TOP, which hugged the icon clones
        // against the top of the full-height container — the "被抬高" (raised) look.
        // (`layoutParams.gravity` below is only how the HOST positions this container,
        // and is irrelevant because the container already fills the host height.)
        left.gravity = Gravity.CENTER_VERTICAL
        left.clipChildren = false
        left.clipToPadding = false
        left.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.MATCH_PARENT
        )
        left.tag = CONTAINER_TAG
        left.visibility = if (state.presentation.visible) View.VISIBLE else View.GONE
        val parent = if (state.isKeyguard) state.anchorWrapper else state.leftHost
        val index = if (state.isKeyguard) {
            parent?.childCount ?: return null
        } else {
            // A moved anchor (indexOfChild = -1) also lands at the start of the row.
            state.anchor?.let { state.leftHost.indexOfChild(it) + 1 } ?: 0
        }
        parent?.addView(left, index)
        state.leftContainer = left
        host.clock.apply(state, animate = false)
        DebugLog.i(TAG, "LeftContainer attached")
        return left
    }

    /**
     * The lockscreen's clock and alarm are FrameLayout children, not a horizontal status-bar
     * container. Keep their original parent/index/layout params and wrap only those host views,
     * then append the module clone container after them.
     */
    private fun ensureKeyguardAnchorWrapper(state: LeftState): LinearLayout? {
        state.anchorWrapper?.let { return it }
        val entries = state.anchorEntries
        if (entries.isEmpty() || entries.any { it.view.parent !== it.parent }) return null
        val parent = entries.first().parent
        val insertAt = entries.minOf { it.index }.coerceIn(0, parent.childCount)
        val wrapper = LinearLayout(parent.context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_INHERIT
            clipChildren = false
            clipToPadding = false
            tag = WRAPPER_TAG
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        entries.sortedBy { it.index }.forEach { entry ->
            parent.removeView(entry.view)
        }
        parent.addView(wrapper, insertAt)
        entries.sortedBy { it.index }.forEach { entry ->
            wrapper.addView(entry.view, entry.layoutParams)
        }
        state.anchorWrapper = wrapper
        return wrapper
    }

    fun teardownState(state: LeftState) {
        host.clock.cancel(state)
        host.releaseCarrierSwap(state)
        removeClones(state)
        state.leftContainer?.let { left ->
            ignoreFailure { (left.parent as? ViewGroup)?.removeView(left) }
            state.leftContainer = null
        }
        state.clones.clear()
        state.migratedSlots = emptySet()
        restoreKeyguardAnchors(state)
    }

    private fun restoreKeyguardAnchors(state: LeftState) {
        val wrapper = state.anchorWrapper ?: return
        val parent = state.anchorEntries.firstOrNull()?.parent ?: return
        runCatching {
            state.anchorEntries.forEach { entry ->
                if (entry.view.parent === wrapper) wrapper.removeView(entry.view)
            }
            if (wrapper.parent === parent) parent.removeView(wrapper)
            state.anchorEntries.sortedBy { it.index }.forEach { entry ->
                if (entry.view.parent == null) {
                    parent.addView(entry.view, entry.index.coerceIn(0, parent.childCount), entry.layoutParams)
                }
            }
        }.onFailure { DebugLog.w(TAG, "failed to restore keyguard clock/alarm placement", it) }
        state.anchorWrapper = null
    }

    /** Idempotent: sees the current right-cluster children and mirrors them into the left. */
    fun syncClones(state: LeftState) {
        val right = state.rightContainer
        val duoOwnsAirplane = HandoverCoordinator.shade.ownsAirplane(right)
        val slots = if (duoOwnsAirplane) host.activeSlots - "airplane" else host.activeSlots
        // 1. Drop clones whose slot is no longer selected or has no live view on the right.
        val it = state.clones.entries.iterator()
        while (it.hasNext()) {
            val (slot, clone) = it.next()
            val child = rightChildForSlot(state, slot)
            if (slot !in slots || child == null) {
                if (slot == "airplane" && duoOwnsAirplane) {
                    cloner.cancel(clone)
                    host.cancelSlot(slot)
                } else {
                    cloner.animateCloneVisibility(clone, false)
                    if (cloner.isAnimating(clone)) continue
                }
                it.remove()
                ignoreFailure { (clone.parent as? ViewGroup)?.removeView(clone) }
                cloner.forget(clone)
                cloner.unregisterDarkReceiver(state.manager, clone)
            }
        }

        // 2. Create / refresh clones in right-container order, airplane first: it leads the row,
        //    where the lockscreen carrier glyph hands over to it. The speed is last, so its changing
        //    width does not move the other icons.
        val failed = LinkedHashSet<String>()
        var targetIndex = 0
        val children = (0 until right.childCount).mapNotNull { right.getChildAt(it) }
            .sortedBy {
                when (host.slotOf(it)) {
                    IconSlotPolicy.SLOT_AIRPLANE -> 0
                    IconSlotPolicy.SLOT_NETWORK_SPEED -> 2
                    else -> 1
                }
            }
        for (child in children) {
            val slot = host.slotOf(child) ?: continue
            if (slot !in slots) continue
            val existing = state.clones[slot]
            val clone = existing ?: createClone(state, child, slot)
            if (clone == null) {
                failed += slot
                continue
            }
            if (!cloner.updateClone(clone, child)) {
                failed += slot
                state.clones.remove(slot)
                ignoreFailure { (clone.parent as? ViewGroup)?.removeView(clone) }
                cloner.forget(clone)
                cloner.unregisterDarkReceiver(state.manager, clone)
                continue
            }
            if (existing == null) {
                state.clones[slot] = clone
                cloner.registerDarkReceiver(state.manager, clone)
            }
            val container = state.leftContainer ?: continue
            if (container.indexOfChild(clone) != targetIndex) {
                container.removeView(clone)
                container.addView(clone, targetIndex.coerceAtMost(container.childCount))
            }
            targetIndex++
        }
        reportMigration(state, slots, failed)
        if (state.clones.isEmpty()) {
            // Do not leave an empty marked container (or a keyguard anchor wrapper) behind while
            // the source icon is still unavailable. The next host icon event can retry cleanly.
            teardownState(state)
            return
        }
        state.migratedSlots = state.clones.keys.toSet()
        applyVisibility(state)
    }

    /** The host refreshes the speed on its views directly, without an icon-manager callback. */
    fun syncSpeed(state: LeftState) {
        val clone = state.clones[IconSlotPolicy.SLOT_NETWORK_SPEED] ?: return
        val child = rightChildForSlot(state, IconSlotPolicy.SLOT_NETWORK_SPEED) ?: return
        cloner.updateClone(clone, child)
    }

    /**
     * Logs which requested slots really moved. A slot that stays on the right is either `absent`
     * (the row has no view for it yet) or `failed` (its clone could not be built), and these need
     * different fixes. Logged only when the settled outcome changes: a host group rebuild re-adds
     * icons one by one, so the report is deferred to the end of the current main-thread pass.
     */
    private fun reportMigration(state: LeftState, wanted: Set<String>, failed: Set<String>) {
        val moved = state.clones.keys.sorted()
        val absent = (wanted - state.clones.keys - failed).sorted()
        val pending = state.pendingMigrationReport
        state.pendingMigrationReport = "moved=$moved failed=${failed.sorted()} absent=$absent"
        if (pending != null) return
        state.leftHost.post {
            val report = state.pendingMigrationReport ?: return@post
            state.pendingMigrationReport = null
            if (report == state.migrationReport) return@post
            state.migrationReport = report
            DebugLog.i(TAG, "left migration surface=${if (state.isKeyguard) "keyguard" else "home"} $report")
        }
    }

    /** The only writer of container visibility, shared by all host callbacks. */
    fun applyVisibility(state: LeftState) {
        state.leftContainer?.let { left ->
            val visibility = if (state.presentation.visible) View.VISIBLE else View.GONE
            if (left.visibility != visibility) left.visibility = visibility
        }
        host.presentationApplied(state)
    }

    private fun createClone(state: LeftState, child: View, slot: String): View? {
        val clone = cloner.createClone(state.leftHost.context, slot) ?: return null
        val container = ensureContainer(state) ?: return null
        container.addView(clone)
        return clone
    }

    private fun rightChildForSlot(state: LeftState, slot: String): View? {
        val right = state.rightContainer
        for (i in 0 until right.childCount) {
            val child = right.getChildAt(i)
            if (host.slotOf(child) == slot) return child
        }
        return null
    }

    fun removeClones(state: LeftState) {
        state.clones.values.forEach { clone ->
            ignoreFailure { (clone.parent as? ViewGroup)?.removeView(clone) }
            cloner.forget(clone)
            cloner.unregisterDarkReceiver(state.manager, clone)
        }
        state.clones.clear()
    }
}
