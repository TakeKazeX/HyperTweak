package com.takekazex.hypertweak.hook.rules.systemui.notification

import android.service.notification.StatusBarNotification
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostContext
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog

/**
 * Notification order in the shade.
 *
 * Pinned apps join the host's own HighPriority section, below heads-up and focus notifications.
 * Only the section predicate is widened: `HighPriorityNotificationHelper` also decides folding and
 * default expansion.
 */
object NotificationOrderHooker : StaticHooker() {
    private const val TAG = "NotificationOrder"
    private const val COLLECTION = "com.android.systemui.statusbar.notification.collection"
    private const val BUCKET_ALERTING = 5

    private val pinned by hookSetting(emptySet<String>()) {
        Preferences.getStringSet(SystemUiSettingsKeys.KEY_NOTIFICATION_PINNED_APPS)
    }

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = pinned.isNotEmpty()

    override fun onHook() {
        if (!isMainProcess) return
        val entry = "$COLLECTION.PipelineEntry".toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, "PipelineEntry", "class not found")
            return
        }
        installPinning(entry)
    }

    private fun installPinning(entry: Class<*>) {
        val target = "$COLLECTION.coordinator.HighPriorityCoordinator\$sectioner\$1"
        val method = target.toClassOrNull()?.let { HostAccess.method(it, "isInSection", entry) }
        if (method == null || method.declaringClass.name != target) {
            DebugLog.hookSkipped(TAG, target, "section predicate not found")
            return
        }
        method.hook("notification_order_pin") {
            after { param ->
                if (pinned.isEmpty() || param.hasThrowable || param.result != false) return@after
                HookFailurePolicy.open(TAG, "pin", Unit) {
                    if (packageOf(param.args[0]) in pinned) param.result = true
                }
            }
        }
        DebugLog.hookRegistered(TAG, "pinned apps section")
    }

    /** Null for bundles, which hold several apps. */
    private fun packageOf(entry: Any?): String? {
        val row = entry?.let { HostAccess.invoke(it, "asListEntry") } ?: return null
        val representative = HostAccess.invoke(row, "getRepresentativeEntry") ?: return null
        return (HostAccess.read(representative, "mSbn") as? StatusBarNotification)?.packageName
    }

    override fun recoverHotReloadHosts() {
        refreshSettings()
    }

    fun refreshSettings(): Boolean = HookFailurePolicy.open(TAG, "refresh", false) {
        if (!isMainProcess) return@open true
        HostAccess.onMain {
            (hookParam.appContext ?: HostContext.appContextOrNull)?.let(NotificationShadePipeline::rebuild) ?: false
        }
    }
}
