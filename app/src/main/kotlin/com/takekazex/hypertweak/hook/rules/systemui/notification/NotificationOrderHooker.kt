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
import java.lang.reflect.Method

/**
 * Notification order in the shade.
 *
 * Pinned apps join the host's own HighPriority section, below heads-up and focus notifications.
 * Only the section predicate is widened: `HighPriorityNotificationHelper` also decides folding and
 * default expansion.
 *
 * Silent notifications sort last inside the Alerting section. The host's Silent section is left
 * unused because entering it also marks the model silent and restyles the row.
 */
object NotificationOrderHooker : StaticHooker() {
    private const val TAG = "NotificationOrder"
    private const val COLLECTION = "com.android.systemui.statusbar.notification.collection"
    private const val BUCKET_ALERTING = 5

    private val pinned by hookSetting(emptySet<String>()) {
        Preferences.getStringSet(SystemUiSettingsKeys.KEY_NOTIFICATION_PINNED_APPS)
    }
    private val sinkSilent by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_SINK_SILENT, false)
    }
    private var highPriority: Pair<Any, Method>? by generationState { null }

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = pinned.isNotEmpty() || sinkSilent

    override fun onHook() {
        if (!isMainProcess) return
        val entry = "$COLLECTION.PipelineEntry".toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, "PipelineEntry", "class not found")
            return
        }
        installPinning(entry)
        installSinking(entry)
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

    private fun installSinking(entry: Class<*>) {
        val target = "$COLLECTION.legacy.NotificationRankingManagerInjectorImplKt\$miuiRankingComparator\$1"
        val method = target.toClassOrNull()?.let { HostAccess.method(it, "compare", entry, entry) }
        if (method == null || method.declaringClass.name != target) {
            DebugLog.hookSkipped(TAG, target, "comparator not found")
            return
        }
        method.hook("notification_order_sink") {
            after { param ->
                // A non-zero result is the host's own tail / system-warning placement.
                if (!sinkSilent || param.hasThrowable || param.result != 0) return@after
                HookFailurePolicy.open(TAG, "sink", Unit) {
                    param.result = sinks(param.args[0]).compareTo(sinks(param.args[1]))
                }
            }
        }
        DebugLog.hookRegistered(TAG, "silent order comparator")
    }

    /** Whether [entry] belongs to the silent tail of the Alerting section. */
    internal fun sinks(entry: Any?): Boolean {
        if (!sinkSilent || entry == null) return false
        val section = HostAccess.read(entry, "attachState")?.let { HostAccess.read(it, "section") } ?: return false
        if (HostAccess.read(section, "bucket") != BUCKET_ALERTING) return false
        // The host's AOSP rule: importance below Default, except media and conversations whose
        // importance the user did not set; a group counts when any child does.
        val (provider, isHighPriority) = highPriority ?: resolveHighPriority()?.also { highPriority = it } ?: return false
        return isHighPriority.invoke(provider, entry, true) == false
    }

    private fun resolveHighPriority(): Pair<Any, Method>? {
        val app = hookParam.appContext ?: HostContext.appContextOrNull ?: return null
        val component = NotificationShadePipeline.component(app) ?: return null
        val provider = HostAccess.provider(component, "highPriorityProvider") ?: return null
        val entry = "$COLLECTION.PipelineEntry".toClassOrNull() ?: return null
        val method = HostAccess.method(provider, "isHighPriority", entry, Boolean::class.javaPrimitiveType!!) ?: return null
        return provider to method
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
