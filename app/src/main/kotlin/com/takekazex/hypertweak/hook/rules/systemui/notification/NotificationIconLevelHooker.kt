package com.takekazex.hypertweak.hook.rules.systemui.notification

import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.cachedDeclaredField
import com.takekazex.hypertweak.hook.base.cachedDeclaredMethod
import com.takekazex.hypertweak.hook.base.cachedPublicField
import com.takekazex.hypertweak.hook.base.cachedPublicMethod
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostRecoveryPhase
import com.takekazex.hypertweak.settings.contract.NotificationIconLevel
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.hook.base.dex.DexFeature
import java.lang.reflect.Field
import java.lang.reflect.Method

/** Status-bar notification icon level ([NotificationIconLevel]).
 *
 * Native HyperOS shows every importance. A non-native level rewrites `ActiveNotificationModel.isSilent`
 * from the channel importance and, for the status-bar call only, makes the shared icon predicate
 * reject silent models regardless of the system "hide silent notifications" flag. AOD, shelf,
 * channel settings and notification sound stay host-owned. Until the DEX predicate is prepared the
 * host keeps its native behavior.
 */
object NotificationIconLevelHooker : StaticHooker() {
    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingLevel by hookSetting(NotificationIconLevel.NATIVE) {
        NotificationIconLevel.normalize(Preferences.getInt(SystemUiSettingsKeys.KEY_NOTIFICATION_ICON_FILTER_MODE, NotificationIconLevel.NATIVE))
    }

    // NATIVE leaves the host alone, so nothing is resolved or hooked until a level is chosen.
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingLevel != NotificationIconLevel.NATIVE

    init {
        hostRecovery(HostRecoveryPhase.WINDOWS) {
            recoverExistingHosts(it.component)
        }
    }

    private const val TAG = "NotifIconLevel"
    private const val BUILDER =
        "com.android.systemui.statusbar.notification.domain.interactor.ActiveNotificationsStoreBuilder"
    private val main = generationMainHandler()
    private val pipelines = instanceTracker()
    private var level by generationState { NotificationIconLevel.NATIVE }
    private var ready by generationState { false }
    @Volatile
    private var retired = false
    init { generationCleanup { retired = true } }
    private var copier: NotificationModelCopy? by generationState { null }
    private var builderField: Field? by generationState { null }
    private var schedule: Method? by generationState { null }
    private val calls = ThreadLocal.withInitial { java.util.ArrayDeque<Pair<Any, Boolean>>() }

    private var rankingField: Field? by generationState { null }
    private var getImportance: Method? by generationState { null }
    private var isSilentField: Field? by generationState { null }

    override fun onPrepareHotReload() {
        retired = true
        calls.remove()
        // Switching off runs on main: rebuild so the existing models drop the rewritten flag once
        // the hooks are gone. A hot reload's replacement generation rebuilds on its own.
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) requestRebuild()
    }

    override fun onHook() {
        if (!isMainProcess) return
        retired = false
        level = settingLevel
        val builderClass = BUILDER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, BUILDER, "class not found")
            return
        }
        // toModel has two single-argument overloads (GroupEntry and NotificationEntry); matching on
        // the parameter count alone can pick the group one, whose return type has no isSilent field.
        val toModel = HostSelect.method(builderClass) {
            name("toModel")
            paramCount(1)
            where("NotificationEntry param") { it.parameterTypes[0].name.endsWith("NotificationEntry") }
        } ?: run {
            DebugLog.hookSkipped(TAG, "$BUILDER#toModel(NotificationEntry)", "method not found")
            return
        }
        if (!resolveReflection(toModel)) {
            DebugLog.hookSkipped(TAG, "$BUILDER#toModel isSilent wiring", "resolve failed")
            return
        }

        toModel.hook("notification_icon_level_model") {
            after { param ->
                if (retired || !ready || level == NotificationIconLevel.NATIVE) return@after
                HookFailurePolicy.open(TAG, "toModel.isSilent", Unit) {
                    val entry = param.args.getOrNull(0) ?: return@open
                    val model = param.result ?: return@open
                    // mRanking is null for synthetic/placeholder entries. Keep the host's own value
                    // instead of treating it as importance 0, which would hide the icon.
                    val ranking = rankingField?.get(entry) ?: return@open
                    val importance = getImportance?.invoke(ranking) as? Int ?: return@open
                    val silent = NotificationIconLevel.silent(importance, level) ?: return@open
                    param.result = copier?.withFlag(model, silent) ?: model
                }
            }
        }
        val pipeline = "com.android.systemui.statusbar.notification.collection.NotifPipeline".toClassOrNull()
        builderField = pipeline?.cachedDeclaredField("mShadeListBuilder", accessible = true)
        schedule = builderField?.type?.cachedDeclaredMethod("scheduleRebuild", Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, accessible = true)
        observeInstances("com.android.systemui.statusbar.notification.collection.NotifPipeline", pipelines)
        prepareDexTargets("notification icon level", resolve = {
            val apk = requireNotNull(hookParam.appInfo?.sourceDir)
            DexRuntime.resolve(
                feature = object : DexFeature { override val id = "systemui.notification_icon_filter"; override val schema = 1 },
                apkPath = apk, cacheDir = dexCacheDirectory,
                compute = { DexRuntime.operands(apk).let(NotificationIconFilterContract::resolve)
                    ?.let(NotificationIconFilterContract::encode).orEmpty() },
                decode = { values, _ -> NotificationIconFilterContract.decode(values, classLoader) },
            )
        }, install = { target ->
            val owner = target.owner.toClass()
            val invoke = HostAccess.requireDeclaredMethod(owner, target.method, Any::class.java, accessible = false)
            val ambient = HostAccess.requireDeclaredField(owner, target.ambientFlag, accessible = true)
            val silent = HostAccess.requireDeclaredField(owner, target.silentFlag, accessible = true)
            target.callers.forEach { (type, name) -> deoptimize(type.toClass().cachedDeclaredMethod(name, Any::class.java, accessible = false)) }
            invoke.hook("notification_icon_level_predicate") {
                before { param ->
                    HookFailurePolicy.open(TAG, "scope status-bar filter", Unit) {
                        if (!retired && level != NotificationIconLevel.NATIVE && !ambient.getBoolean(param.thisObject)) {
                            val original = silent.getBoolean(param.thisObject)
                            val stack = calls.get() ?: return@open
                            stack.push(param.thisObject to original)
                            silent.setBoolean(param.thisObject, false)
                        }
                    }
                }
                after { param ->
                    HookFailurePolicy.open(TAG, "restore filter flag", Unit) {
                        val stack = calls.get() ?: return@open
                        if (stack.peek()?.first === param.thisObject) {
                            silent.setBoolean(param.thisObject, stack.pop().second)
                            if (stack.isEmpty()) calls.remove()
                        }
                    }
                }
            }
            ready = true
            refreshSettings()
            DebugLog.hookRegistered(TAG, "status-bar icon level predicate")
        })
    }

    fun refreshSettings() {
        Preferences.invalidateRuntimeReadCache()
        level = settingLevel
        main.post { if (!retired) requestRebuild() }
    }

    fun recoverExistingHosts(component: Any?) {
        HookFailurePolicy.open(TAG, "recover notification pipeline", Unit) {
            val provider = component?.let { com.takekazex.hypertweak.hook.base.HostAccess.read(it, "notifPipelineProvider") }
            provider?.javaClass?.cachedPublicMethod("get", accessible = true)?.invoke(provider)?.let(pipelines::add)
            requestRebuild()
        }
    }

    private fun requestRebuild() {
        HookFailurePolicy.open(TAG, "rebuild current notification icons", Unit) {
            val field = builderField ?: return@open
            val method = schedule ?: return@open
            pipelines.snapshot().forEach { pipeline -> field.get(pipeline)?.let { method.invoke(it, 0, false) } }
        }
    }

    /** Caches the reflective members used on the hot path; false when any of them is missing. */
    private fun resolveReflection(toModel: Method): Boolean {
        rankingField = runCatching { toModel.parameterTypes[0].cachedPublicField("mRanking", accessible = false) }.getOrNull()
        getImportance = rankingField?.let { field ->
            runCatching { HostAccess.requirePublicMethod(field.type, "getImportance", accessible = false) }.getOrNull()
        }
        isSilentField = runCatching { HostAccess.requirePublicField(toModel.returnType, "isSilent", accessible = false) }.getOrNull()
        copier = isSilentField?.let { NotificationModelCopy(toModel.returnType, it) }
        return rankingField != null && getImportance != null && isSilentField != null
    }
}
