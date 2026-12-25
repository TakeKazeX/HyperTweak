package com.takekazex.hypertweak.hook.rules.systemui.icon.duo

import com.takekazex.hypertweak.presentation.icon.duo.DuoSurface

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import com.takekazex.hypertweak.hook.base.BaseHooker
import com.takekazex.hypertweak.hook.rules.systemui.icon.IconRenderComponent
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.rules.systemui.aod.AodIconSettings
import com.takekazex.hypertweak.hook.rules.systemui.aod.AODHooker
import com.takekazex.hypertweak.hook.rules.systemui.icon.SlotMaskApplier
import com.takekazex.hypertweak.settings.contract.AodSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Field
import java.lang.reflect.Method

/** Owns AOD phase discovery and native keyguard-row restoration. */
internal class DuoAodController(owner: BaseHooker, private val host: Host) : IconRenderComponent(owner) {
    interface Host {
        val enabled: Boolean
        val standardEnabled: Boolean
        val epoch: Int
        val batteryLayoutField: Field?
        val visibilityMethod: Method?
        fun refresh()
        fun restore(binding: DuoBinding)
        fun setPrivacyInset(binding: DuoBinding, inset: Int)
        fun setNativeAirplaneMasked(binding: DuoBinding, masked: Boolean)
    }
    private companion object {
        const val TAG = "DuoSignal"
        const val BATTERY_ANIMATION_WATCHDOG_MS = 1500L
    }
    private val main = Handler(Looper.getMainLooper())
    private var batteryAodMode: Field? = null
    private var batteryRealStyle: Field? = null

    fun resolveBatteryAnimation(batteryClass: Class<*>) {
        batteryAodMode = field(batteryClass, "mToAod")?.takeIf { it.type == Boolean::class.javaPrimitiveType }
        batteryRealStyle = field(batteryClass, "mStoreRealStyle")?.takeIf { it.type == Int::class.javaPrimitiveType }
    }

    fun startBatteryAnimation(binding: DuoBinding, toAod: Boolean, animate: Boolean) {
        // Style 3 animates the adjacent icon containers but does not fade/switch the battery.
        val nativeStyle = batteryRealStyle?.getInt(binding.battery)
        binding.batteryAnimationToAod = toAod.takeIf {
            animate && batteryAodMode != null && nativeStyle != null && nativeStyle != 3
        }
        binding.batteryAnimationDeadline = SystemClock.uptimeMillis() + BATTERY_ANIMATION_WATCHDOG_MS
    }

    private var dozingRead: (() -> Boolean?)? = null
    fun retire() {
        dozingRead = null
        batteryAodMode = null
        batteryRealStyle = null
    }
    private fun read(target: Any, name: String) = HostAccess.read(target, name)
    private fun field(type: Class<*>, name: String) = HostAccess.field(type, name)
    private inline fun guarded(action: () -> Unit) {
        runCatching(action).onFailure { DebugLog.w(TAG, "host callback failed", it) }
    }
    fun resolveDozingSource() {
        if (dozingRead != null) return
        val managerClass = FullAodDozingSource.MANAGER.toClassOrNull() ?: run {
            DebugLog.w(TAG, "full-AOD manager missing; AOD options stay off the lock-screen row")
            return
        }
        runCatching {
            val source = FullAodDozingSource(managerClass,
                requireNotNull(FullAodDozingSource.REGISTRY.toClassOrNull()),
                requireNotNull(FullAodDozingSource.API.toClassOrNull()))
            // Also cover cold startup before the registry has published its lazy manager.
            val token = host.epoch
            managerClass.observeConstructors {
                after { param ->
                    source.bind(param.thisObject)
                    main.post { if (host.enabled && token == host.epoch) guarded { host.refresh() } }
                }
            }
            dozingRead = { runCatching(source::read).getOrNull() }
            DebugLog.d(TAG, if (source.read() == null) "dozing source waiting for native manager" else "dozing source resolved")
        }.onFailure {
            DebugLog.w(TAG, "full-AOD dozing contract unavailable; preserving native row", it)
        }
    }

    /** Current keyguard phase, from the dozing flag and the attached keyguard host. */
    fun phaseFor(keyguardRoot: View?): AodHostPhase {
        val root = keyguardRoot ?: return AodHostPhase.UNKNOWN
        if (!root.isAttachedToWindow) return AodHostPhase.UNKNOWN
        return AodKeyguardPolicy.phaseFromDozing(dozingRead?.invoke(), true)
    }

    /** Keyguard-row decision for one pass; every non-keyguard surface is unconditionally Duo. */
    fun keyguardDecision(binding: DuoBinding): KeyguardRowDecision {
        val root = binding.keyguardRoot
            ?: return KeyguardRowDecision.of(AodHostPhase.UNKNOWN, KeyguardRowOwner.DUO)
        val dozing = dozingRead?.invoke()
        var phase = AodKeyguardPolicy.phaseForFrame(
            host.enabled, root.isAttachedToWindow, binding.rowPhase
        ) { dozing }
        val animationToAod = binding.batteryAnimationToAod
        if (host.enabled && root.isAttachedToWindow && animationToAod != null) {
            val nativeAod = batteryAodMode?.getBoolean(binding.battery)
            val finished = nativeAod == animationToAod && dozing == animationToAod &&
                binding.battery.alpha >= 1f
            if (nativeAod == null || finished || SystemClock.uptimeMillis() >= binding.batteryAnimationDeadline) {
                binding.batteryAnimationToAod = null
            } else {
                phase = AodKeyguardPolicy.phaseForBatteryAnimation(animationToAod, nativeAod)
                // The original View is GONE while Duo owns the row and may not invalidate it.
                binding.parent.postInvalidateOnAnimation()
            }
        } else if (phase == AodHostPhase.LIT && binding.fullAodNativeState != null &&
            batteryRealStyle?.getInt(binding.battery) != 3 &&
            batteryAodMode?.getBoolean(binding.battery) == true) {
            // Wake dozing can clear before the animation handshake arrives. Style 3 is excluded:
            // its animated wake never resets mToAod, so waiting for it would hold the row forever.
            phase = AodHostPhase.TRANSITIONING
        }
        val settings = if (phase == AodHostPhase.LIT || phase == AodHostPhase.UNKNOWN)
            AodIconSettings.defaults() else AodIconSettings.current()
        return AodKeyguardPolicy.decide(
            phase = phase,
            standardDuo = host.standardEnabled,
            aodCustomized = settings.customized,
            aodDuo = settings.duo,
            // Capability, never the current mode: it selects the AOD renderer only inside an
            // AOD phase, where the dozing flag has already proven the AOD surface is showing.
            fullAodRendering = AODHooker.isFullscreenSupported()
        )
    }

    /** A full-AOD handshake may change the keyguard state outside a reconciliation. */
    fun observeHandshake(binding: DuoBinding, toLockScreen: Boolean) {
        if (binding.surface != DuoSurface.KEYGUARD) return
        val root = binding.keyguardRoot ?: return
        val phase = AodKeyguardPolicy.phaseAfterHandshake(
            toLockScreen, root.isAttachedToWindow, dozingRead?.invoke())
        if (binding.rowPhase == phase) return
        val previous = binding.rowPhase
        binding.rowPhase = phase
        DebugLog.d(TAG) { "keyguard handshake toLockScreen=" + toLockScreen +
            " phase=" + previous.name + "->" + phase.name }
    }

    /**
     * Hides the native row for an AOD frame that cannot render. Only an AOD phase owns that: a
     * lit lock screen keeps whatever the host and the regular Duo columns decided.
     */
    fun hideForAod(binding: DuoBinding) {
        if (keyguardDecision(binding).keepsNativeRow) {
            host.restore(binding)
            return
        }
        binding.view.visibility = View.INVISIBLE
        binding.battery.visibility = View.GONE
        binding.aodNativeSuppressed = true
    }

    /** Releases every keyguard-row change this binding owns and returns the native row. */
    fun releaseKeyguardRow(binding: DuoBinding, phase: AodHostPhase) {
        restoreNativeFullAod(binding)
        host.restore(binding)
        binding.rowPhase = phase
    }
    /** Keep the keyguard icon lease through AOD so the host's fade never exposes stock icons. */
    fun holdHiddenAod(binding: DuoBinding) {
        binding.view.visibility = View.INVISIBLE
        binding.battery.visibility = View.GONE
        binding.aodNativeSuppressed = true
        // Restoring the lease here exposes the original stacked/mobile row while the host's
        // mStatusIconContainer alpha is still above zero.
        SlotMaskApplier.setDuoMask(binding.icons, true, com.takekazex.hypertweak.presentation.icon.PlanSurface.AOD)
        host.setNativeAirplaneMasked(binding, true)
    }

    fun showNativeFullAod(binding: DuoBinding, settings: AodIconSettings) {
        val battery = binding.battery as? ViewGroup ?: return
        val icon = read(battery, "mBatteryDigitalView") as? View ?: return
        val percent = read(battery, "mBatteryPercentContainer") as? View ?: return
        if (binding.fullAodNativeState == null) {
            binding.fullAodNativeState = FullAodNativeState(icon, percent)
        }
        if (binding.active) {
            if (host.batteryLayoutField?.get(binding.parent) === binding.view) {
                host.batteryLayoutField?.set(binding.parent, battery)
            }
            binding.active = false
            requestBatteryLayout(binding.parent)
        }
        binding.view.visibility = View.INVISIBLE
        host.setPrivacyInset(binding, 0)
        field(binding.parent.javaClass, "mIsHideBattery")?.setBoolean(binding.parent, false)
        // The mask only bridges to the lit Duo row. Without that row the host fades the whole icon
        // container itself, and lifting a mask on wake would replay every icon's appear animation.
        val bridgesDuo = host.standardEnabled
        SlotMaskApplier.setDuoMask(binding.icons, bridgesDuo, com.takekazex.hypertweak.presentation.icon.PlanSurface.AOD)
        host.setNativeAirplaneMasked(binding, bridgesDuo)
        applyFullAodNativeChildren(binding)
        val rowVisibility = if (settings.showRow) View.VISIBLE else View.GONE
        if (battery.visibility != rowVisibility) battery.visibility = rowVisibility
        positionNativeFullAod(binding)
        binding.aodNativeSuppressed = true
    }

    /**
     * The host shows the icon beside the percentage only in its AOD style: `toggleAodMode(true)`
     * switches `mBatteryStyle` to 3, and its Folme `showView`/`hideView` own the children's
     * visibility and alpha. Before that switch (and after the switch back) style 1/2 still owns
     * them, and its `onMeasure` skips the percentage container. Writing VISIBLE there left the
     * container laid out from stale measurements, so the module never forces a child visible.
     */
    private fun hostInAodStyle(battery: View): Boolean =
        (batteryAodMode?.getBoolean(battery) ?: read(battery, "mToAod")) == true &&
            read(battery, "mBatteryStyle") == 3

    /**
     * Style 3 is what guards the children (it is the only style that measures the pair), so the
     * AOD options stay applied through the wake fade until the host switches back on its own.
     * The state exists only between [showNativeFullAod] and [restoreNativeFullAod].
     */
    private fun ownsNativeChildren(binding: DuoBinding): Boolean =
        binding.surface == DuoSurface.KEYGUARD && binding.fullAodNativeState != null &&
            !AodIconSettings.current().duo && hostInAodStyle(binding.battery)

    /** Hides only what the AOD options turned off, and hands back only what the module hid. */
    fun applyFullAodNativeChildren(binding: DuoBinding) {
        val state = binding.fullAodNativeState ?: return
        if (!ownsNativeChildren(binding)) return
        val settings = AodIconSettings.current()
        state.iconHidden = setModuleHidden(state.iconContainer, !settings.batteryIcon, state.iconHidden)
        state.percentHidden = setModuleHidden(state.percentContainer, !settings.percent, state.percentHidden)
    }

    /** In the AOD style the host wants both children VISIBLE; only the module's GONE is undone. */
    private fun setModuleHidden(view: View, hide: Boolean, wasHidden: Boolean): Boolean {
        if (hide) {
            if (view.visibility != View.GONE) view.visibility = View.GONE
            return true
        }
        if (wasHidden && view.visibility == View.GONE) view.visibility = View.VISIBLE
        return false
    }

    /** The host lays the percentage after the icon; only the left option reorders the pair. */
    fun positionNativeFullAod(binding: DuoBinding) {
        val state = binding.fullAodNativeState ?: return
        val battery = binding.battery
        val icon = state.iconContainer.takeIf { it.isVisible }
        val percent = state.percentContainer.takeIf { it.isVisible }
        val left = AodIconSettings.current().percentPosition == AodSettingsKeys.AOD_PERCENT_POSITION_LEFT
        if (left && icon != null && percent != null && battery.width > 0 && ownsNativeChildren(binding)) {
            // Style 3 measures icon + percentage only; a charging view still fading out is not
            // part of the measured width and must not shift the pair.
            val start = battery.paddingLeft
            val iconLeft = start + percent.measuredWidth
            percent.layout(start, percent.top, start + percent.measuredWidth, percent.bottom)
            icon.layout(iconLeft, icon.top, iconLeft + icon.measuredWidth, icon.bottom)
            state.reordered = true
        }
    }

    fun restoreNativeFullAod(binding: DuoBinding) {
        val state = binding.fullAodNativeState ?: return
        // Cleared first: the host calls below re-enter the battery hooks, which must see no state.
        binding.fullAodNativeState = null
        val battery = binding.battery as? ViewGroup ?: return
        if (state.iconHidden && state.iconContainer.visibility == View.GONE &&
            read(battery, "mBatteryStyle") != 2) {
            state.iconContainer.visibility = View.VISIBLE
        }
        if (state.percentHidden) {
            // The host's own writer re-derives the percentage and charging views for its current
            // style, including their Folme alpha, instead of replaying a stale visibility.
            runCatching { HostAccess.method(battery, "updateChargeAndText")?.invoke(battery) }
                .onFailure { DebugLog.w(TAG, "native battery text refresh failed", it) }
        }
        if (state.reordered) battery.requestLayout()
        host.visibilityMethod?.invoke(battery)
        binding.aodNativeSuppressed = false
        DebugLog.d(TAG) { "full-AOD row released iconHidden=${state.iconHidden} percentHidden=${state.percentHidden}" }
    }
}
