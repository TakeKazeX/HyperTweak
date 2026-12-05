package com.takekazex.hypertweak.hook.rules.systemui.icon

import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.settings.contract.NotificationIconLimit

import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.view.View
import android.view.ViewGroup
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog

/**
 * Adjusts the integer emitted by NotificationIconObserver's existing max-icon combine transform.
 * The concrete `maxIconFlow` is deliberately left untouched because AOD and status-bar binders
 * consume that concrete flow type.
 *
 * Bounds come from [NotificationIconLimit], which the settings row also uses.
 */
object NotificationMaxNumberHooker : StaticHooker() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingStatusbarNotificationMax by hookSetting(false) {
        Preferences.iconConfig().boolean(PlatformSettingsKeys.KEY_STATUSBAR_NOTIFICATION_MAX)
    }
    private val settingStatusbarNotificationIconMax by hookSetting(NotificationIconLimit.DEFAULT) {
        Preferences.iconConfig().int(PlatformSettingsKeys.KEY_STATUSBAR_NOTIFICATION_ICON_MAX)
    }

    init {
        hostRecovery(HostRecoveryPhase.ICONS, icons = true) {
            if (enabled || restoreNativeLimit) {
                recoverExistingViews(it.views)
                restoreNativeLimit = false
            }
        }
    }

    private const val TAG = "IconTuner"
    private const val TRANSFORM_CLASS =
        "com.android.systemui.statusbar.policy.NotificationIconObserver\$maxIconFlow\$1"

    private var enabled by generationState { false }
    private var maximum by generationState { NotificationIconLimit.DEFAULT }

    @Volatile private var restoreNativeLimit = false

    override fun saveHotReloadState(): Any = enabled || restoreNativeLimit

    override fun restoreHotReloadState(state: Any?) {
        // A disabled replacement still needs one native emission if its predecessor overrode it.
        restoreNativeLimit = state == true && !enabled
    }

    override fun onPrepareHotReload() {
        maximum = NotificationIconLimit.DEFAULT
    }

    internal fun recoverExistingViews(views: List<View>) {
        // Both status-bar and full-AOD consumers collect the cold maxIconFlow while attached.
        // A real detach/attach disposes their old collection and replays current host inputs.
        // Preserve the view, parent, index and LayoutParams; do not replace the concrete flow.
        views.filter { it.javaClass.name == "com.android.systemui.statusbar.phone.NotificationIconContainer" }
            .filter { it.isAttachedToWindow }.forEach { view ->
                val parent = view.parent as? ViewGroup ?: return@forEach
                val index = parent.indexOfChild(view)
                val params = view.layoutParams
                parent.removeView(view)
                try { parent.addView(view, index.coerceAtMost(parent.childCount), params) }
                finally {
                    if (view.parent == null) parent.addView(view, index.coerceAtMost(parent.childCount), params)
                }
                view.requestLayout()
            }
    }

    override fun onHook() {
        enabled = settingStatusbarNotificationMax
        maximum = NotificationIconLimit.clamp(
            settingStatusbarNotificationIconMax
        )
        if (!enabled) {
            DebugLog.hookSkippedDebug(TAG, "NotificationMaxNumber", "disabled")
            return
        }
        val transformClass = TRANSFORM_CLASS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, TRANSFORM_CLASS, "class not found")
            return
        }
        val invoke = HostSelect.method(transformClass) { name("invoke"); paramCount(3) } ?: run {
            DebugLog.hookSkipped(TAG, "$TRANSFORM_CLASS#invoke", "method not found")
            return
        }
        deoptimize(invoke)
        invoke.hook {
            after { param ->
                if (enabled && param.result is Number) param.result = maximum
            }
        }
        DebugLog.hookRegistered(TAG, "NotificationIconObserver maxIconFlow transform=$maximum")
    }
}
