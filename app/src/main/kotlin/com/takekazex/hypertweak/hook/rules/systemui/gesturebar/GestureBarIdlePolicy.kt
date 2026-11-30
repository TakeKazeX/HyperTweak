package com.takekazex.hypertweak.hook.rules.systemui.gesturebar

/** Everything the idle auto-hide needs to know about the primary display at one moment. */
internal data class GestureBarIdleInputs(
    /** The auto-hide switch is on and the current hook generation is live. */
    val enabled: Boolean,
    /** Hide-everywhere already owns the bar; auto-hide has nothing to add. */
    val hideEverywhere: Boolean,
    /** The bottom-edge touch observer is attached, so a hidden bar can be brought back. */
    val touchObserverAttached: Boolean,
    /** A task probe answered after the idle deadline asked for one. */
    val evidenceFresh: Boolean,
    /** The newest primary-display task is the launcher's Home surface. */
    val launcherHome: Boolean,
    /** Recents owns the bottom of the screen, reported or still being tracked. */
    val overviewOrSession: Boolean,
    val keyguardLocked: Boolean,
)

/**
 * Decides whether the gesture bar may fade out after the idle delay.
 *
 * The bar only auto-hides over an application. Each condition fails closed: without a touch
 * observer the user could never bring the bar back, and without a fresh task answer the module
 * cannot tell an application from the desktop, so the bar stays where the platform put it.
 */
internal object GestureBarIdlePolicy {
    fun mayHide(inputs: GestureBarIdleInputs): Boolean = with(inputs) {
        enabled && !hideEverywhere && touchObserverAttached && evidenceFresh &&
            !launcherHome && !overviewOrSession && !keyguardLocked
    }

    /** Whether a touch that starts at [y] (display coordinates) belongs to the bar's edge. */
    fun inBottomZone(y: Float, zoneTop: Float): Boolean = y >= zoneTop
}
