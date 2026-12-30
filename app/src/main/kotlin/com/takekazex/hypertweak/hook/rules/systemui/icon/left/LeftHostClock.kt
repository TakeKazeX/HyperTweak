package com.takekazex.hypertweak.hook.rules.systemui.icon.left

import android.animation.ObjectAnimator
import android.util.Pair
import android.util.SparseArray
import android.view.Display
import android.view.animation.PathInterpolator
import com.takekazex.hypertweak.hook.base.HostAccess

/**
 * Hides the home left icons with the clock while an app disables it. The launcher does this in
 * Recents: the host then fades the clock, notification icons and system icons one by one and leaves
 * their parents visible, so a container beside the clock would stay on screen.
 *
 * Only `transitionAlpha` changes. The host keeps the hidden clock's space, and `alpha` belongs to
 * the control-center handover and the lockscreen carrier swap. Main thread only.
 */
internal class LeftHostClock {
    var hidden = false
        private set

    /** True when the flag changed. [commandQueue] keeps the flags last sent for each display. */
    fun read(commandQueue: Any): Boolean {
        val displays = HostAccess.read(commandQueue, "mDisplayDisabled") as SparseArray<*>
        val flags = (displays.get(Display.DEFAULT_DISPLAY) as Pair<*, *>?)?.first as Int? ?: 0
        val next = flags and DISABLE_CLOCK != 0
        return (next != hidden).also { hidden = next }
    }

    fun apply(state: LeftState, animate: Boolean) {
        val container = state.leftContainer?.takeUnless { state.isKeyguard } ?: return
        cancel(state)
        val target = if (hidden) 0f else 1f
        if (!animate || !container.isShown) {
            container.transitionAlpha = target
            return
        }
        state.clockFade = ObjectAnimator.ofFloat(container, "transitionAlpha", target).apply {
            duration = FADE_MS
            interpolator = if (hidden) ALPHA_OUT else ALPHA_IN
            start()
        }
    }

    fun cancel(state: LeftState) {
        state.clockFade?.cancel()
        state.clockFade = null
    }

    private companion object {
        /** `StatusBarManager.DISABLE_CLOCK`. */
        const val DISABLE_CLOCK = 0x00800000
        /** The clock's own fade in `HomeStatusBarViewBinderInjector.startAnimation`. */
        const val FADE_MS = 160L
        val ALPHA_IN = PathInterpolator(0.4f, 0f, 1f, 1f)
        val ALPHA_OUT = PathInterpolator(0f, 0f, 0.8f, 1f)
    }
}
