package com.takekazex.hypertweak.hook.rules.systemui.notification

import android.service.notification.StatusBarNotification
import android.util.ArraySet
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostContext
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.platform.StaticFieldWriter
import java.lang.reflect.Field

object NotificationGroupHooker : StaticHooker() {
    private const val TAG = "NotificationGroups"
    private const val BASE = "com.android.systemui.statusbar.notification"
    private const val COLLECTION = "$BASE.collection"
    private const val EXPANDED = 500 // Host's DEBUG_NOTIFICATION limit
    private val expand by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_EXPAND_GROUPS, false)
    }
    private val ungroup by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_UNGROUP, false)
    }
    private val together by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_NOTIFICATION_KEEP_TOGETHER, false)
    }
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = expand || ungroup

    private var visibleLimit: Field? = null
    private var original = 0

    init {
        generationCleanup {
            HostAccess.onMain {
                visibleLimit?.let { StaticFieldWriter.setInt(it, original) }
                visibleLimit = null
            }
        }
    }

    override fun onHook() {
        if (!isMainProcess) return
        val builder = "$COLLECTION.ShadeListBuilder".toClassOrNull() ?: return
        val group = "$COLLECTION.GroupEntry".toClassOrNull() ?: return
        HookFailurePolicy.open(TAG, "per-app limit", Unit) {
            val coordinator = "$COLLECTION.coordinator.CountLimitCoordinator".toClassOrNull() ?: return@open
            val listener = "$COLLECTION.inflation.BindEventManager\$Listener".toClassOrNull() ?: return@open
            val entry = "$COLLECTION.NotificationEntry".toClassOrNull() ?: return@open
            val callback = "$COLLECTION.coordinator.CountLimitCoordinator\$\$ExternalSyntheticLambda0"
                .toClassOrNull() ?: return@open
            if (!listener.isAssignableFrom(callback) ||
                callback.declaredFields.singleOrNull { it.type == coordinator } == null) return@open
            HostAccess.method(callback, "onViewBound\$1", entry)?.hook {
                before { param -> if (expand) param.result = null }
            }
        }
        HookFailurePolicy.open(TAG, "grouping", Unit) { installGrouping(builder, group) }
        HookFailurePolicy.open(TAG, "expanded limit", Unit) {
            val container = "$BASE.stack.NotificationChildrenContainer".toClassOrNull() ?: return@open
            val coordinator = "$COLLECTION.coordinator.PreparationCoordinator".toClassOrNull() ?: return@open
            val limit = HostAccess.field(container, "NUMBER_OF_CHILDREN_WHEN_CHILDREN_EXPANDED") ?: return@open
            val cutoff = HostAccess.field(coordinator, "mChildBindCutoff") ?: return@open
            val inflate = HostAccess.method(coordinator, "inflateRequiredGroupViews", group) ?: return@open
            // Force initialization before overriding the value used to compute CHILD_BIND_CUTOFF.
            val nativeCutoff = HostAccess.field(coordinator, "CHILD_BIND_CUTOFF")?.getInt(null) ?: return@open
            if (nativeCutoff != limit.getInt(null) + 1) return@open
            // ART may have folded the initialized static final into these layout methods.
            val int = Int::class.javaPrimitiveType!!
            val bool = Boolean::class.javaPrimitiveType!!
            val viewState = "$BASE.stack.ExpandableViewState".toClassOrNull() ?: return@open
            listOfNotNull(
                HostAccess.method(container, "getNumberOfChildrenWhenExpanded"),
                HostAccess.method(container, "getMaxAllowedVisibleChildren", bool),
                HostAccess.method(container, "getMaxContentHeight"),
                HostAccess.method(container, "onLayout", bool, int, int, int, int),
                HostAccess.method(container, "onMeasure", int, int),
                HostAccess.method(container, "updateState", viewState)
            ).forEach { deoptimize(it) }
            original = nativeCutoff - 1
            visibleLimit = limit
            inflate.hook {
                before { param ->
                    if (expand && !ungroup) HookFailurePolicy.open(TAG, "bind", Unit) {
                        cutoff.setInt(param.thisObject, EXPANDED + 1)
                    }
                }
                after { param ->
                    HookFailurePolicy.open(TAG, "restore bind", Unit) {
                        cutoff.setInt(param.thisObject, nativeCutoff)
                    }
                }
            }
            HostAccess.onMain { applyLimit() }
        }
    }

    private fun installGrouping(builder: Class<*>, group: Class<*>) {
        val entry = "$COLLECTION.PipelineEntry".toClassOrNull() ?: return
        val list = List::class.java
        val index = Int::class.javaPrimitiveType!!
        val prune = HostAccess.method(builder, "pruneGroupEntry", group, index, entry,
            list, ArraySet::class.java, Set::class.java, list) ?: return
        val promote = HostAccess.method(builder, "pruneGroupAtIndexAndPromoteAnyChildren",
            entry, list, group, index, list) ?: return
        val finish = HostAccess.method(builder, "pruneIncompleteGroups", list) ?: return
        val children = HostAccess.field(group, "mUnmodifiableChildren") ?: return
        deoptimize(finish)
        prune.hook {
            before { param ->
                if (!ungroup) return@before
                HookFailurePolicy.open(TAG, "promote children", Unit) {
                    val a = param.args
                    if ((children.get(a[0]) as? List<*>)?.isNotEmpty() == true) {
                        promote.invoke(param.thisObject, a[2], a[3], a[0], a[1], a[6])
                        param.result = null
                    }
                }
            }
        }
        finish.hook {
            after { param ->
                if (!ungroup || !together || param.hasThrowable) return@after
                HookFailurePolicy.open(TAG, "order", Unit) {
                    val state = HostAccess.read(param.thisObject, "mPipelineState") ?: return@open
                    // FINALIZE_FILTERING, after the last prune and before render listeners.
                    if (HostAccess.read(state, "mState") != 8) return@open
                    @Suppress("UNCHECKED_CAST")
                    val rows = param.args[0] as? MutableList<Any> ?: return@open
                    orderNotifications(rows) { row ->
                        val sbn = HostAccess.read(row, "mSbn") as? StatusBarNotification ?: return@orderNotifications null
                        val attach = HostAccess.read(row, "attachState") ?: return@orderNotifications null
                        val section = HostAccess.read(attach, "section") ?: return@orderNotifications null
                        NotificationPosition(section, sbn.user, sbn.packageName)
                    }
                }
            }
        }
    }

    private fun applyLimit() {
        visibleLimit?.let { StaticFieldWriter.setInt(it, if (expand && !ungroup) EXPANDED else original) }
    }

    override fun recoverHotReloadHosts() {
        refreshSettings()
    }

    fun refreshSettings(): Boolean = HookFailurePolicy.open(TAG, "refresh", false) {
        if (!isMainProcess) return@open true
        HostAccess.onMain {
            applyLimit()
            val app = hookParam.appContext ?: HostContext.appContextOrNull ?: return@onMain false
            val component = HostAccess.read(app, "mSysUIComponent")
                ?: HostAccess.read(app, "mInitializer")?.let { HostAccess.invoke(it, "getSysUIComponent") }
                ?: return@onMain false
            val builder = HostAccess.provider(component, "shadeListBuilderProvider") ?: return@onMain false
            val choreographer = HostAccess.read(builder, "mChoreographer") ?: return@onMain false
            HostAccess.invoke(choreographer, "schedule")
            true
        }
    }
}
