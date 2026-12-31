package com.takekazex.hypertweak.hook.rules.systemui.icon.duo

import com.takekazex.hypertweak.hook.rules.systemui.icon.AirplaneGlyphTargets
import android.content.Context
import android.graphics.Matrix
import android.graphics.Picture
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.rules.systemui.icon.EndpointOwnership
import com.takekazex.hypertweak.hook.rules.systemui.icon.HandoverCoordinator
import com.takekazex.hypertweak.hook.rules.systemui.icon.IconHostPorts
import com.takekazex.hypertweak.hook.rules.systemui.icon.PanelHub
import com.takekazex.hypertweak.hook.rules.systemui.icon.WifiPipelineAdapter
import com.takekazex.hypertweak.hook.rules.systemui.icon.signalEndpointVisible
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.presentation.icon.MobileSignalState
import com.takekazex.hypertweak.presentation.icon.duo.DuoContent
import com.takekazex.hypertweak.presentation.icon.duo.DuoExpandedStyle
import com.takekazex.hypertweak.presentation.icon.duo.DuoNetworkDestination
import com.takekazex.hypertweak.presentation.icon.duo.DuoPolicy
import com.takekazex.hypertweak.presentation.icon.duo.DuoSignalBars
import com.takekazex.hypertweak.presentation.icon.duo.DuoSizes
import com.takekazex.hypertweak.presentation.icon.duo.DuoSurface
import com.takekazex.hypertweak.presentation.icon.duo.NativeWifiDrawable
import com.takekazex.hypertweak.presentation.icon.duo.SignalBarMorph
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.util.WeakHashMap

// Published on settings acceptance; hook callbacks perform no storage reads.
private val settingCcHideDate by hookSetting(false) { Preferences.iconConfig().controlCenter.hideDate }
private val settingCcCarrierTwoLine by hookSetting(false) { Preferences.iconConfig().controlCenter.carrierTwoLine }

internal fun prepareDuoPanelHandoverSettings() { settingCcHideDate }

/** Owns proxy transforms, signal overlays and network/airplane handover leases. */
internal class DuoPanelHandover(private val host: Host) {
    interface Host {
        val panelStretchHeight: Float
        val panelProgress: Float
        val panelVisible: Boolean
        val expandedStyle: DuoExpandedStyle
        val shadeSwitchSettledToControlCenter: Boolean
        val small5GaEnabled: Boolean
        val componentSizes: DuoSizes
        val enabled: Boolean
        val mobile: MobileSignalState
        fun bindings(): Collection<DuoBinding>
        fun owns(binding: DuoBinding): Boolean
        fun slotIndex(subId: Int): Int?
        fun destinationSignal(context: Context, level: Int): Picture?
        fun rowMorph(context: Context, row: Int, rows: Int): SignalBarMorph?
        fun signalBars(context: Context): DuoSignalBars?
    }
    private companion object {
        const val TAG = "DuoSignal"
        const val AIRPLANE_SLOT = "airplane"
    }
    private val main = Handler(Looper.getMainLooper())
    private val statusIconOwners get() = HandoverCoordinator.statusIcons
    private val stackedOwners = EndpointOwnership<View>()
    private fun read(target: Any, name: String) = HostAccess.read(target, name)
    private fun ancestor(view: View, name: String) = HostAccess.ancestor(view, name)
    private val panelMatrix = Matrix()
    private val inversePanelMatrix = Matrix()
    private val panelPoint = FloatArray(2)

    /**
     * Home/expanded endpoints are stable for one shade gesture. Resolving them on every expansion
     * callback walked the whole status-icon tree (including reflective slot reads) at frame rate.
     */
    private class PanelResolution(
        val home: DuoBinding,
        val expanded: DuoBinding,
        val proxyRoot: View,
        val expandedRoot: View
    ) {
        fun valid(binding: DuoBinding): Boolean =
            home.active && home.view.isAttachedToWindow &&
                expanded.battery.isAttachedToWindow && expanded.parent.rootView === binding.parent.rootView &&
                proxyRoot.isAttachedToWindow && expandedRoot.isAttachedToWindow &&
                home.view.display?.displayId == binding.view.display?.displayId
    }
    private val resolutions = WeakHashMap<DuoBinding, PanelResolution>()

    private fun screenAnchor(view: View): DuoPanelPoint {
        panelMatrix.reset()
        view.transformMatrixToGlobal(panelMatrix)
        panelPoint[0] = if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) 0f else view.width.toFloat()
        panelPoint[1] = view.height / 2f
        panelMatrix.mapPoints(panelPoint)
        return DuoPanelPoint(panelPoint[0], panelPoint[1])
    }

    private fun screenVector(view: View, x: Float, y: Float): DuoPanelPoint {
        panelMatrix.reset()
        (view.parent as? View)?.transformMatrixToGlobal(panelMatrix)
        panelPoint[0] = x; panelPoint[1] = y
        panelMatrix.mapVectors(panelPoint)
        return DuoPanelPoint(panelPoint[0], panelPoint[1])
    }

    fun restoreProxyPosition(binding: DuoBinding) {
        binding.proxyRoot?.let { root ->
            root.translationX = binding.proxyX.restore(root.translationX)
            root.translationY = binding.proxyY.restore(root.translationY)
        }
        binding.proxyRoot = null
    }

    private fun positionProxy(binding: DuoBinding, root: View, home: View, target: View,
                              expandedRoot: View, progress: Float) {
        if (binding.proxyRoot !== root) restoreProxyPosition(binding)
        val translated = screenAnchor(target)
        val translation = screenVector(expandedRoot, expandedRoot.translationX, expandedRoot.translationY)
        val endpoint = DuoPanelPoint(translated.x - translation.x, translated.y - translation.y)
        val stretch = screenVector(expandedRoot, 0f, -host.panelStretchHeight * (1f - progress))
        val desired = DuoPanelGeometry.position(screenAnchor(home), endpoint, progress, stretch)
        val actual = screenAnchor(binding.view)
        panelMatrix.reset()
        (root.parent as? View)?.transformMatrixToGlobal(panelMatrix)
        if (!panelMatrix.invert(inversePanelMatrix)) { restoreProxyPosition(binding); return }
        panelPoint[0] = desired.x - actual.x; panelPoint[1] = desired.y - actual.y
        inversePanelMatrix.mapVectors(panelPoint)
        binding.proxyRoot = root
        root.translationX = binding.proxyX.apply(root.translationX, panelPoint[0])
        root.translationY = binding.proxyY.apply(root.translationY, panelPoint[1])
    }

    fun hideExpandedDots(binding: DuoBinding): Boolean =
        binding.surface != DuoSurface.HOME && binding.surface != DuoSurface.KEYGUARD &&
        host.expandedStyle == DuoExpandedStyle.KEEP_DUO &&
        IconHostPorts.header.supportsCompactLayout(binding.battery) &&
        settingCcHideDate &&
        settingCcCarrierTwoLine

    fun clearSignalMotions(binding: DuoBinding) {
        binding.stackedSignalMotion.clear()
        if (binding.dotsInMotion) {
            binding.dotsInMotion = false
            binding.view.icon.hideSignalDots = hideExpandedDots(binding)
            binding.view.invalidate()
        }
        binding.signalMotions.values.forEach { it.clear() }
        binding.signalMotions.clear()
        binding.signalTargets.values.forEach { HandoverCoordinator.release(it, binding) }
        binding.signalTargets.clear()
        binding.view.icon.hiddenDotRows = emptySet()
        if (binding.view.icon.hiddenSignalRows.isNotEmpty()) {
            binding.view.icon.hiddenSignalRows = emptySet()
            binding.view.invalidate()
        }
    }

    private fun updateSignalMotions(binding: DuoBinding, home: DuoBinding, expanded: DuoBinding, root: ViewGroup?) {
        val content = home.view.icon.content
        val wifi = content?.wifiLevel != null
        val dots = wifi || home.view.icon.cellularDots
        val picture = if (dots) home.view.icon.signalDotsPicture() else home.view.icon.cellularSignalPicture
        if (root == null || content == null || picture == null || content.airplaneMode) {
            clearSignalMotions(binding); return
        }
        val rows = if (dots) home.view.icon.signalDotRows() else content.cellularSignalRows
        // Without carrier replacements the real endpoint is one complete stacked slot.
        val stacked = if (rows.none { HandoverCoordinator.signalTarget(expanded.icons, it.subId) != null })
            HandoverCoordinator.stackedTarget(expanded.icons) else null
        if (stacked != null) {
            binding.signalMotions.values.forEach { it.clear() }; binding.signalMotions.clear()
            binding.signalTargets.values.forEach { HandoverCoordinator.release(it, binding) }
            binding.signalTargets.clear()
            val ready = binding.stackedSignalMotion.update(root, home.view, home.view.icon, stacked,
                rows.indices.mapNotNull { host.rowMorph(binding.battery.context, it, rows.size) },
                host.signalBars(binding.battery.context), host.panelProgress, stackedOwners)
            applySignalMasks(binding, dots, if (ready) rows.indices.toSet() else emptySet(), dots && ready)
            return
        }
        binding.stackedSignalMotion.clear()
        val used = HashSet<Int>()
        val hidden = HashSet<Int>()
        var dotsReady = false
        rows.forEachIndexed { index, row ->
            val carrier = HandoverCoordinator.signalTarget(expanded.icons, row.subId)
            val target = carrier ?: nativeSignalView(expanded, row.subId) ?: return@forEachIndexed
            val hasBounds = if (dots) home.view.icon.signalDotsBounds(binding.signalPictureCrop, binding.signalSourceBounds, index)
                else home.view.icon.signalRowBounds(index, binding.signalPictureCrop, binding.signalSourceBounds)
            if (!hasBounds) return@forEachIndexed
            if (binding.signalTargets[row.subId] !== target) {
                binding.signalMotions.remove(row.subId)?.clear()
                binding.signalTargets.remove(row.subId)?.let { HandoverCoordinator.release(it, binding) }
                if (carrier != null && !HandoverCoordinator.acquire(carrier, binding)) return@forEachIndexed
                binding.signalTargets[row.subId] = target
            }
            val motion = binding.signalMotions.getOrPut(row.subId) { SignalRowMotion() }
            val destinationPicture = if (dots) host.destinationSignal(binding.battery.context, row.level) else null
            val dotMorph = if (dots) host.signalBars(binding.battery.context)?.let {
                home.view.icon.signalDotMorph(index, it)
            } else null
            if (motion.update(root, home.view, binding.signalSourceBounds, target, picture,
                    binding.signalPictureCrop, home.view.icon.foreground, host.panelProgress, destinationPicture, roundDotSource = dots, dotMorph = dotMorph,
                    barMorph = if (!dots) host.rowMorph(binding.battery.context, index, rows.size) else null)) {
                if (dots) dotsReady = true
                hidden += index
            }
            used += row.subId
        }
        binding.signalMotions.keys.toList().filter { it !in used }.forEach { subId ->
            binding.signalMotions.remove(subId)?.clear()
            binding.signalTargets.remove(subId)?.let { HandoverCoordinator.release(it, binding) }
        }
        applySignalMasks(binding, dots, hidden, dotsReady)
    }

    private fun applySignalMasks(binding: DuoBinding, dots: Boolean, hidden: Set<Int>, dotsReady: Boolean) {
        if (binding.dotsInMotion != dotsReady) {
            binding.dotsInMotion = dotsReady
            binding.view.icon.hideSignalDots = hideExpandedDots(binding)
            binding.view.invalidate()
        }
        val dotRows = if (dots) hidden else emptySet()
        if (binding.view.icon.hiddenDotRows != dotRows) {
            binding.view.icon.hiddenDotRows = dotRows
            binding.view.invalidate()
        }
        if (binding.view.icon.hiddenSignalRows != hidden) {
            binding.view.icon.hiddenSignalRows = hidden
            binding.view.invalidate()
        }
    }

    private fun nativeSignalView(binding: DuoBinding, subId: Int): View? {
        val root = binding.icons as? ViewGroup ?: return null
        val id = binding.networkIds["mobile_signal"]?.takeIf { it != 0 } ?: return null
        fun find(group: ViewGroup): View? {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (read(child, "subId") == subId) {
                    return child.findViewById<View>(id)?.takeIf { signalEndpointVisible(it, root) }
                }
                if (child is ViewGroup) find(child)?.let { return it }
            }
            return null
        }
        return find(root)
    }

    fun clearAirplaneMotion(binding: DuoBinding) {
        binding.airplaneMotion.clear()
        if (binding.view.icon.hideAirplane) {
            binding.view.icon.hideAirplane = false
            binding.view.invalidate()
        }
    }

    fun clearNetworkMotion(binding: DuoBinding) {
        binding.networkMotionSettle?.let(main::removeCallbacks)
        binding.networkMotionSettle = null
        binding.networkMotionProgress = 0f
        binding.panelMotion.clear()
        binding.carrierTarget?.let { HandoverCoordinator.release(it, binding) }
        binding.carrierTarget = null
        if (binding.view.icon.hideNetwork) {
            binding.view.icon.hideNetwork = false
            binding.view.invalidate()
        }
    }

    /** The next gesture resolves its endpoints from the current host tree. */
    fun clearResolutions() = resolutions.clear()

    fun clearPanelMotion(binding: DuoBinding) {
        binding.statusIconsMotion.clear()
        binding.powerMotion.clear()
        clearNetworkMotion(binding)
        clearAirplaneMotion(binding)
    }

    fun hasActiveProxy(root: View): Boolean = host.enabled && host.bindings().any {
        it.active && it.surface == DuoSurface.COLLAPSED_PROXY &&
            ancestor(it.view, "com.android.systemui.controlcenter.phone.widget.ControlCenterFakeStatusIcons") === root
    }

    fun updatePanelBinding(binding: DuoBinding) {
        if (binding.surface != DuoSurface.COLLAPSED_PROXY) return
        val borrowed = binding.borrowsWifi
        // Only the in-flight branch of movePanelBinding borrows the home glyph.
        binding.borrowsWifi = false
        binding.borrowedWifi = null
        movePanelBinding(binding)
        // Returned this frame. This frame's reconcile already ran with the borrow, and a settled
        // panel may draw no further frame, so put the proxy's own glyph back now.
        if (borrowed && !binding.borrowsWifi) {
            binding.view.icon.nativeWifi = binding.wifiGlyph?.takeIf { it.isReady() }
        }
    }

    private fun movePanelBinding(binding: DuoBinding) {
        binding.panelArrival.observe(host.panelProgress, host.panelVisible)
        fun clearPosition() { clearPanelMotion(binding); clearSignalMotions(binding); restoreProxyPosition(binding) }
        if (PanelHub.state.shadeSwitching) {
            clearPosition()
            return
        }
        // The host just switched between full shade pages. A later expansion=1 callback must not
        // start the six-frame home-to-carrier settle from the cleared proxy's progress=0.
        if (host.shadeSwitchSettledToControlCenter && host.panelProgress >= 0.999f) return
        if (!binding.active || !host.panelVisible) {
            resolutions.remove(binding)
            clearPosition(); return
        }
        if (binding.view.width <= 0) { clearPosition(); return }
        val resolved = resolutions[binding]?.takeIf { it.valid(binding) } ?: run {
            val proxyRoot = ancestor(binding.view,
                "com.android.systemui.controlcenter.phone.widget.ControlCenterFakeStatusIcons")
                ?: run { clearPosition(); return }
            val home = host.bindings().firstOrNull { it.active && it.surface == DuoSurface.HOME &&
                it.view.isLaidOut && it.view.display?.displayId == binding.view.display?.displayId }
            val expanded = host.bindings().firstOrNull { it.surface == DuoSurface.EXPANDED &&
                it.parent.rootView === binding.parent.rootView && ancestor(it.battery,
                    "com.android.systemui.controlcenter.phone.widget.ControlCenterStatusBarIcon") != null }
            if (home == null || expanded == null) { clearPosition(); return }
            val probe = if (expanded.active) expanded.view else expanded.battery
            val expandedRoot = ancestor(probe,
                "com.android.systemui.controlcenter.phone.widget.ControlCenterStatusBarIcon")
                ?: run { clearPosition(); return }
            PanelResolution(home, expanded, proxyRoot, expandedRoot).also { resolutions[binding] = it }
        }
        val proxyRoot = resolved.proxyRoot
        val home = resolved.home
        val expanded = resolved.expanded
        val expandedRoot = resolved.expandedRoot
        val target = if (expanded.active) expanded.view else expanded.battery
        if (!target.isLaidOut || target.width <= 0) { clearPosition(); return }
        if (PanelHub.fade && host.panelProgress >= 1f) binding.panelArrival.arrive()
        if (binding.panelArrival.settled || PanelHub.fade) {
            // A temporary header endpoint (for example while brightness hides the backdrop)
            // must neither move the proxy home nor replay its Wi-Fi/signal overlays.
            // The fade style only aligns the proxy; the host crossfades the two rows.
            positionProxy(binding, proxyRoot, home.view, target, expandedRoot,
                if (binding.panelArrival.settled) 1f else host.panelProgress)
            clearSignalMotions(binding)
            clearPanelMotion(binding)
            return
        }
        val content = binding.view.icon.content
        binding.borrowsWifi = true
        binding.borrowedWifi = home.view.icon.nativeWifi
        binding.view.icon.nativeWifi = binding.borrowedWifi
        if (content == null) { clearPanelMotion(binding); return }
        val root = proxyRoot.rootView as? ViewGroup
        val wifi = content.wifiLevel != null
        val destination = DuoPolicy.networkDestination(HandoverCoordinator.ownsNetwork(expanded.icons, wifi))
        val sourceVisible = if (wifi) content.wifiLevelToDraw != null
            else content.hasCellularSignal && content.networkLabel != null
        val networkTarget = if (!sourceVisible || content.airplaneMode && !wifi) null else when (destination) {
            DuoNetworkDestination.NONE -> null
            DuoNetworkDestination.CARRIER -> HandoverCoordinator.networkTarget(
                expanded.icons, wifi, host.mobile.activeDataSubId)
            DuoNetworkDestination.NATIVE -> nativeNetworkView(expanded, wifi)
        }
        val powerProgress = if (expanded.active && host.expandedStyle == DuoExpandedStyle.KEEP_DUO &&
            networkTarget != null && host.panelProgress >= 1f) binding.networkMotionProgress else host.panelProgress
        updatePowerMotion(binding, home, expanded, proxyRoot, target, expandedRoot, powerProgress)
        if (root != null) updateStatusIcons(binding, home, expanded, root, powerProgress)
        updateSignalMotions(binding, home, expanded, root)
        if (root != null) updateAirplaneMotion(binding, home.view, expanded, root, content, host.panelProgress)
        if (networkTarget == null || root == null) {
            clearNetworkMotion(binding)
            if (host.panelProgress >= 1f) {
                clearPanelMotion(binding)
                binding.panelArrival.arrive()
            }
            return
        }
        if (host.panelProgress >= 1f && binding.networkMotionProgress >= 1f) return
        val carrierTarget = networkTarget.takeIf { destination == DuoNetworkDestination.CARRIER }
        if (binding.carrierTarget !== carrierTarget) clearNetworkMotion(binding)
        if (carrierTarget != null) {
            if (!HandoverCoordinator.acquire(carrierTarget, binding)) {
                clearNetworkMotion(binding); return
            }
            binding.carrierTarget = carrierTarget
        }
        if (host.panelProgress >= 1f) {
            settlePanelMotion(binding, root, home.view, networkTarget, content,
                home.view.icon.foreground, home.view.icon.nativeWifi as? NativeWifiDrawable)
            return
        }
        binding.networkMotionSettle?.let(main::removeCallbacks)
        binding.networkMotionSettle = null
        binding.networkMotionProgress = host.panelProgress
        val hidden = binding.panelMotion.update(root, home.view, networkTarget, content,
            home.view.icon.foreground, host.panelProgress, host.small5GaEnabled, host.componentSizes,
            home.view.icon.nativeWifi as? NativeWifiDrawable)
        if (binding.view.icon.hideNetwork != hidden) {
            binding.view.icon.hideNetwork = hidden
            binding.view.invalidate()
        }
    }

    private fun updateStatusIcons(binding: DuoBinding, home: DuoBinding, expanded: DuoBinding,
                                  root: ViewGroup, progress: Float) {
        // Left clones have a separate source window and controller; never take their endpoint twice.
        binding.statusIconsMotion.excludedSlots =
            IconHostPorts.left.homeSlots()
        binding.statusIconsMotion.update(root, home.icons, binding.icons, expanded.icons, progress, statusIconOwners)
    }

    private fun updatePowerMotion(binding: DuoBinding, home: DuoBinding, expanded: DuoBinding,
                                  proxyRoot: View, target: View, expandedRoot: View, progress: Float) {
        positionProxy(binding, proxyRoot, home.view, target, expandedRoot, progress)
        val root = proxyRoot.rootView as? ViewGroup
        if (root != null && expanded.active && host.expandedStyle == DuoExpandedStyle.KEEP_DUO) {
            binding.powerMotion.update(root, home.view, binding.view, expanded.view, expandedRoot, progress)
        } else binding.powerMotion.clear()
    }

    private fun updateAirplaneMotion(binding: DuoBinding, source: View, expanded: DuoBinding,
                                     root: ViewGroup, content: DuoContent, progress: Float) {
        // A carrier label drawing the airplane glyph takes over the header's native slot.
        val glyph = AirplaneGlyphTargets.controlCenter()?.takeIf { it.view?.rootView === root }
        val icons = expanded.icons as? ViewGroup
        val target = glyph?.view ?: icons?.let { group ->
            (0 until group.childCount).asSequence().map { group.getChildAt(it) }
                .firstOrNull { read(it, "mSlot") == AIRPLANE_SLOT && it.isLaidOut && it.width > 0 }
        }
        val hidden = if (content.airplaneMode && target != null) {
            val home = host.bindings().firstOrNull { it.view === source }
            val sourceColor = home?.view?.icon?.foreground ?: binding.view.icon.foreground
            binding.airplaneMotion.update(root, source, target, content,
                sourceColor, progress, host.small5GaEnabled, host.componentSizes, glyphTarget = glyph)
        } else { binding.airplaneMotion.clear(); false }
        if (binding.view.icon.hideAirplane != hidden) {
            binding.view.icon.hideAirplane = hidden
            binding.view.invalidate()
        }
    }

    /** Finish one-step panel opens with the same short travel used while the user drags. */
    private fun settlePanelMotion(
        binding: DuoBinding,
        root: ViewGroup,
        source: View,
        target: View,
        content: DuoContent,
        color: Int,
        nativeWifi: NativeWifiDrawable?
    ) {
        if (binding.networkMotionSettle != null) return
        val from = binding.networkMotionProgress.coerceIn(0f, 1f)
        if (from >= 1f) {
            clearPanelMotion(binding)
            binding.networkMotionProgress = 1f
            binding.panelArrival.arrive()
            return
        }
        val runnable = DuoPanelSettle(from, object : DuoPanelSettle.Host {
            override fun current(task: Runnable) = binding.networkMotionSettle === task
            override fun live() = host.enabled && host.panelVisible && host.owns(binding)
            override fun progress(value: Float) { binding.networkMotionProgress = value }
            override fun draw(value: Float) {
                val expanded = host.bindings().firstOrNull { it.surface == DuoSurface.EXPANDED &&
                    it.parent.rootView === binding.parent.rootView }
                if (expanded != null) updateAirplaneMotion(binding, source, expanded, root, content, value)
                if (expanded?.active == true && host.expandedStyle == DuoExpandedStyle.KEEP_DUO) {
                    val home = host.bindings().firstOrNull { it.view === source }
                    val proxyRoot = ancestor(binding.view,
                        "com.android.systemui.controlcenter.phone.widget.ControlCenterFakeStatusIcons")
                    val expandedRoot = ancestor(expanded.view,
                        "com.android.systemui.controlcenter.phone.widget.ControlCenterStatusBarIcon")
                    if (home != null && proxyRoot != null && expandedRoot != null)
                        updatePowerMotion(binding, home, expanded, proxyRoot, expanded.view, expandedRoot, value)
                }
                if (expanded != null) host.bindings().firstOrNull { it.view === source }?.let { home ->
                    updateStatusIcons(binding, home, expanded, root, value)
                }
                val hidden = binding.panelMotion.update(root, source, target, content, color,
                    value, host.small5GaEnabled, host.componentSizes, nativeWifi)
                if (binding.view.icon.hideNetwork != hidden) {
                    binding.view.icon.hideNetwork = hidden
                    binding.view.invalidate()
                }
            }
            override fun clear() = clearPanelMotion(binding)
            override fun arrive() = binding.panelArrival.arrive()
            override fun post(task: Runnable) { main.postDelayed(task, 24L) }
            override fun failed(error: Throwable) { DebugLog.w(TAG, "Duo panel hand-over settle failed", error) }
        })
        binding.networkMotionSettle = runnable
        main.postDelayed(runnable, 24L)
    }

    private fun nativeNetworkView(binding: DuoBinding, wifi: Boolean): View? {
        fun byId(root: View, name: String): View? = binding.networkIds[name]?.takeIf { it != 0 }
            ?.let { root.findViewById<View>(it) }?.takeIf { signalEndpointVisible(it, binding.icons) }
        if (wifi) return binding.networkIds["wifi_signal"]?.let {
            WifiPipelineAdapter.nativeGlyph(binding.icons, it)
        }?.takeIf { signalEndpointVisible(it, binding.icons) }
        val group = binding.icons as? ViewGroup ?: return null
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child.isVisible && read(child, "subId") == host.mobile.activeDataSubId)
                return byId(child, "mobile_type_single") ?: byId(child, "mobile_type")
        }
        return null
    }

}
