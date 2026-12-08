package com.takekazex.hypertweak.settings.contract

/** Action assigned to one bottom corner swipe gesture. */
internal sealed interface BottomCornerAction {
    val spec: String
    val nativeSlot: Int

    data object FollowSystem : BottomCornerAction {
        override val spec = "follow_system"
        override val nativeSlot = BottomCornerActions.FOLLOW_SYSTEM
    }

    data object Off : BottomCornerAction {
        override val spec = "off"
        override val nativeSlot = BottomCornerActions.OFF
    }

    data object DefaultAssistant : BottomCornerAction {
        override val spec = "default_assistant"
        override val nativeSlot = BottomCornerActions.DEFAULT_ASSISTANT
    }

    data object GoogleLens : BottomCornerAction {
        override val spec = "google_lens"
        override val nativeSlot = BottomCornerActions.GOOGLE_LENS
    }

    data object CircleToSearch : BottomCornerAction {
        override val spec = "circle_to_search"
        override val nativeSlot = BottomCornerActions.CIRCLE_TO_SEARCH
    }

    data object Flashlight : BottomCornerAction {
        override val spec = "flashlight"
        override val nativeSlot = BottomCornerActions.CUSTOM_GATE
    }

    data object ForceStop : BottomCornerAction {
        override val spec = "force_stop"
        override val nativeSlot = BottomCornerActions.CUSTOM_GATE
    }

    data object Screenshot : BottomCornerAction {
        override val spec = "screenshot"
        override val nativeSlot = BottomCornerActions.CUSTOM_GATE
    }

    data object PreviousApp : BottomCornerAction {
        override val spec = "previous_app"
        override val nativeSlot = BottomCornerActions.CUSTOM_GATE
    }

    data object LockScreen : BottomCornerAction {
        override val spec = "lock_screen"
        override val nativeSlot = BottomCornerActions.CUSTOM_GATE
    }

    data object ExpandNotifications : BottomCornerAction {
        override val spec = "expand_notifications"
        override val nativeSlot = BottomCornerActions.CUSTOM_GATE
    }

    data object ExpandControlCenter : BottomCornerAction {
        override val spec = "expand_control_center"
        override val nativeSlot = BottomCornerActions.CUSTOM_GATE
    }

    data class Assistant(val packageName: String) : BottomCornerAction {
        override val spec = "${BottomCornerActions.ASSISTANT_PREFIX}$packageName"
        override val nativeSlot = BottomCornerActions.CUSTOM_GATE
    }
}

/**
 * Two three-bit choices carried atomically through the native settings snapshot, paired with
 * per-side string specs for extended actions and specific installed assistants.
 */
internal object BottomCornerActions {
    const val FOLLOW_SYSTEM = 0
    const val OFF = 1
    const val DEFAULT_ASSISTANT = 2
    const val GOOGLE_LENS = 3
    const val CIRCLE_TO_SEARCH = 4

    /**
     * Native launcher wire slot for all custom actions beyond Lens / Circle to Search.
     * Reuses the existing admitted slot (2) so the launcher passes the side marker to SystemUI
     * without changing the native ABI.
     */
    const val CUSTOM_GATE = DEFAULT_ASSISTANT

    const val ASSISTANT_PREFIX = "assistant:"

    /** Secure setting key holding the monotonic uptime deadline for a temporary assistant switch. */
    const val TEMP_ASSISTANT_LEASE_KEY = "hypertweak_temp_assist_until"

    /** Upper bound on a temporary assistant lease so a stale value cannot block alignment forever. */
    const val MAX_TEMP_ASSISTANT_LEASE_MS = 180_000L

    private val PACKAGE_NAME_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    fun action(packed: Int, right: Boolean): Int = (packed ushr if (right) 3 else 0) and 7

    fun valid(packed: Int): Boolean =
        packed in 0..63 && action(packed, false) <= CIRCLE_TO_SEARCH &&
            action(packed, true) <= CIRCLE_TO_SEARCH

    fun withAction(packed: Int, right: Boolean, action: Int): Int {
        val shift = if (right) 3 else 0
        return (packed and (7 shl shift).inv()) or (action shl shift)
    }

    fun uses(packed: Int, choice: Int): Boolean = action(packed, false) == choice || action(packed, true) == choice

    fun parse(spec: String): BottomCornerAction? = when (spec) {
        BottomCornerAction.FollowSystem.spec -> BottomCornerAction.FollowSystem
        BottomCornerAction.Off.spec -> BottomCornerAction.Off
        BottomCornerAction.DefaultAssistant.spec -> BottomCornerAction.DefaultAssistant
        BottomCornerAction.GoogleLens.spec -> BottomCornerAction.GoogleLens
        BottomCornerAction.CircleToSearch.spec -> BottomCornerAction.CircleToSearch
        BottomCornerAction.Flashlight.spec -> BottomCornerAction.Flashlight
        BottomCornerAction.ForceStop.spec -> BottomCornerAction.ForceStop
        BottomCornerAction.Screenshot.spec -> BottomCornerAction.Screenshot
        BottomCornerAction.PreviousApp.spec -> BottomCornerAction.PreviousApp
        BottomCornerAction.LockScreen.spec -> BottomCornerAction.LockScreen
        BottomCornerAction.ExpandNotifications.spec -> BottomCornerAction.ExpandNotifications
        BottomCornerAction.ExpandControlCenter.spec -> BottomCornerAction.ExpandControlCenter
        else -> {
            if (!spec.startsWith(ASSISTANT_PREFIX)) {
                null
            } else {
                val pkg = spec.removePrefix(ASSISTANT_PREFIX)
                if (pkg.length <= 256 && PACKAGE_NAME_REGEX.matches(pkg)) {
                    BottomCornerAction.Assistant(pkg)
                } else {
                    null
                }
            }
        }
    }

    fun validSpec(spec: String): Boolean = spec.isEmpty() || parse(spec) != null

    fun fromLegacySlot(slot: Int): BottomCornerAction = when (slot) {
        FOLLOW_SYSTEM -> BottomCornerAction.FollowSystem
        OFF -> BottomCornerAction.Off
        DEFAULT_ASSISTANT -> BottomCornerAction.DefaultAssistant
        GOOGLE_LENS -> BottomCornerAction.GoogleLens
        CIRCLE_TO_SEARCH -> BottomCornerAction.CircleToSearch
        else -> BottomCornerAction.FollowSystem
    }

    /**
     * Resolves the effective action for one side. A valid per-side string spec takes precedence;
     * an empty spec falls back to the legacy 3-bit slot in [packed] for seamless upgrades.
     */
    fun resolve(packed: Int, leftSpec: String, rightSpec: String, right: Boolean): BottomCornerAction {
        val spec = if (right) rightSpec else leftSpec
        if (spec.isNotEmpty()) {
            parse(spec)?.let { return it }
        }
        return fromLegacySlot(action(packed, right))
    }

    fun uses(packed: Int, leftSpec: String, rightSpec: String, target: BottomCornerAction): Boolean =
        resolve(packed, leftSpec, rightSpec, false) == target ||
            resolve(packed, leftSpec, rightSpec, true) == target
}
