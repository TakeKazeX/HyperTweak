package com.takekazex.hypertweak.hook.rules.systemui.notification

import android.service.notification.StatusBarNotification
import android.view.ViewGroup
import androidx.core.view.children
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
 * Shows notifications from selected apps expanded by default.
 *
 * `RowAppearanceCoordinator` sets every row's default expansion on each list pass; HyperOS leaves
 * it off outside a built-in channel list. The argument is rewritten on entry, so a row never
 * collapses and expands again within a pass. The host still puts the user's own expand or collapse
 * and hidden content first.
 *
 * A closed group draws one line per child whatever the child's state, so groups open as well, but
 * only inside an open shade: a heads-up summary is as tall as its open group.
 */
object NotificationExpandHooker : StaticHooker() {
    private const val TAG = "NotificationExpand"
    private const val BASE = "com.android.systemui.statusbar.notification"
    private const val ROW = "$BASE.row.ExpandableNotificationRow"
    private const val STACK = "$BASE.stack.NotificationStackScrollLayout"
    private const val GROUPS = "$BASE.collection.render.GroupExpansionManagerImpl"
    private const val ADAPTER = "$BASE.collection.EntryAdapter"

    private val apps by hookSetting(emptySet<String>()) {
        Preferences.getStringSet(SystemUiSettingsKeys.KEY_NOTIFICATION_EXPANDED_APPS)
    }

    private var setGroupExpanded: Method? by generationState { null }

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = apps.isNotEmpty()

    override fun onHook() {
        if (!isMainProcess) return
        val row = ROW.toClassOrNull()
        val bool = Boolean::class.javaPrimitiveType!!
        val method = row?.let { HostAccess.method(it, "setSystemExpanded", bool) }
        if (method == null) {
            DebugLog.hookSkipped(TAG, "$ROW#setSystemExpanded", "method not found")
            return
        }
        method.hook("notification_expand_default") {
            before { param ->
                if (apps.isEmpty() || param.args[0] != false) return@before
                HookFailurePolicy.open(TAG, "expand", Unit) {
                    if (packageOf(param.thisObject) in apps) param.args[0] = true
                }
            }
            after { param ->
                if (apps.isEmpty()) return@after
                HookFailurePolicy.open(TAG, "group pass", Unit) { syncGroup(param.thisObject, isShadeOpen(param.thisObject)) }
            }
        }
        DebugLog.hookRegistered(TAG, "default expansion")
        installGroups(row)
    }

    private fun installGroups(row: Class<*>) {
        val bool = Boolean::class.javaPrimitiveType!!
        val adapter = ADAPTER.toClassOrNull()
        val expand = GROUPS.toClassOrNull()?.takeIf { adapter != null }?.let { HostAccess.method(it, "setGroupExpanded", adapter!!, bool) }
        val shade = STACK.toClassOrNull()?.let { HostAccess.method(it, "setIsExpanded", bool) }
        val keyguard = HostAccess.method(row, "setOnKeyguard", bool)
        if (expand == null || shade == null || keyguard == null) {
            DebugLog.hookSkipped(TAG, "group expansion", "group, shade or keyguard state not found")
            return
        }
        // Runs on every frame of a shade drag. The host animates group changes while its own flag
        // says the shade is open, so open groups before that flag is set and close them after it clears.
        shade.hook("notification_expand_shade") {
            before { param ->
                if (apps.isEmpty() || param.args[0] != true) return@before
                HookFailurePolicy.open(TAG, "shade open", Unit) {
                    if (HostAccess.read(param.thisObject, "mIsExpanded") == false) syncGroups(param.thisObject, open = true)
                }
            }
            after { param ->
                if (apps.isEmpty() || param.args[0] != false) return@after
                HookFailurePolicy.open(TAG, "shade close", Unit) { syncGroups(param.thisObject, open = false) }
            }
        }
        keyguard.hook("notification_expand_keyguard") {
            after { param ->
                if (apps.isEmpty()) return@after
                HookFailurePolicy.open(TAG, "keyguard", Unit) { syncGroup(param.thisObject, isShadeOpen(param.thisObject)) }
            }
        }
        setGroupExpanded = expand
        DebugLog.hookRegistered(TAG, "group expansion")
    }

    private fun syncGroups(stack: Any?, open: Boolean) {
        (stack as? ViewGroup)?.children?.filter { it.javaClass.name == ROW }?.forEach { syncGroup(it, open) }
    }

    /** Opens or closes the group headed by [row]; what the user did to it wins. */
    private fun syncGroup(row: Any?, open: Boolean) {
        val expand = setGroupExpanded ?: return
        if (row == null || HostAccess.read(row, "mIsSummaryWithChildren") != true || packageOf(row) !in apps) return
        val userExpanded = HostAccess.read(row, "mUserExpanded") == true
        val userCollapsed = !userExpanded && HostAccess.read(row, "mHasUserChangedExpansion") == true
        val allowed = open && HostAccess.read(row, "mOnKeyguard") == false
        val expanded = HostAccess.invoke(row, "isGroupExpanded") == true
        val target = when {
            allowed && !expanded && !userCollapsed -> true
            !allowed && expanded && !userExpanded -> false
            else -> return
        }
        val adapter = HostAccess.read(row, "mEntryAdapter") ?: return
        // The host rejects opening a group that has left the list.
        if (target && HostAccess.invoke(adapter, "getParent") == null) return
        expand.invoke(HostAccess.read(row, "mGroupExpansionManager"), adapter, target)
    }

    private fun isShadeOpen(row: Any?): Boolean {
        val ambient = row?.let { HostAccess.invoke(it, "getInjector") }?.let { HostAccess.read(it, "ambientState") }
        return ambient != null && HostAccess.read(ambient, "mShadeExpanded") == true
    }

    /** Null for bundles, which hold several apps and have no entry of their own. */
    private fun packageOf(row: Any?): String? {
        if (row == null || HostAccess.read(row, "mIsBundle") == true) return null
        val entry = HostAccess.invoke(row, "getEntry") ?: return null
        return (HostAccess.read(entry, "mSbn") as? StatusBarNotification)?.packageName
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
