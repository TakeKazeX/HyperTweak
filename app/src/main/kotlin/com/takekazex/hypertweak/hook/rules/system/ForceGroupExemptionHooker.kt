package com.takekazex.hypertweak.hook.rules.system

import android.service.notification.StatusBarNotification
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex.Value
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Method

internal object ForceGroupExemptionHooker : StaticHooker() {
    private const val TAG = "ForceGroupExemption"
    private val packages by hookSetting(emptySet<String>()) {
        Preferences.getStringSet(PlatformSettingsKeys.KEY_FORCE_GROUP_EXEMPT_APPS)
    }
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = packages.isNotEmpty()
    private val main by lazy { generationMainHandler() }
    @Volatile private var detach: Method? = null

    init { generationCleanup { detach = null } }

    override fun recoverHotReloadHosts() {
        val method = detach ?: return
        if (packages.isEmpty() || generationRetired) return
        main.post {
            if (generationRetired || method !== detach || packages.isEmpty()) return@post
            HookFailurePolicy.open(TAG, "restore active groups", Unit) {
                ForceGroupRecovery.restore(method, packages)
            }
        }
    }

    override fun onHook() {
        prepareDexTargets(name = TAG, resolve = {
            val index = DexRuntime.operands("/system_ext/framework/miui-services.jar")
            ForceGroupContract.resolve(index)?.let { index.method(it, classLoader) }
        }) { target ->
            installDexContract {
                target.hook("notification_force_group_exemption") {
                    after { param ->
                        if (generationRetired || param.hasThrowable || param.result != false) return@after
                        val sbn = param.args[0] as? StatusBarNotification ?: return@after
                        HookFailurePolicy.open(TAG, "check notification publisher", Unit) {
                            if (sbn.opPkg in packages) param.result = true
                        }
                    }
                }
            }
            DebugLog.hookRegistered(TAG, "notification grouping exemption")
            prepareDexTargets(name = "ForceGroupRecovery", resolve = {
                val index = DexRuntime.operands("/system/framework/services.jar")
                ForceGroupContract.detach(index)?.let { index.method(it, classLoader) }
            }) { method ->
                detach = method
                recoverHotReloadHosts()
            }
        }
    }
}

internal object ForceGroupContract {
    // Identifies the ROM's decision method only. Selected publishers need no notification flag.
    private const val EXTRA = "miui_skipForceGroup"
    private const val OWNER = "Lcom/android/server/notification/NotificationManagerServiceImpl;"
    private const val SBN = "Landroid/service/notification/StatusBarNotification;"
    private const val HELPER = "Lcom/android/server/notification/GroupHelper;"
    private const val RECORD = "Lcom/android/server/notification/NotificationRecord;"
    private const val GROUP = "Lcom/android/server/notification/GroupHelper\$FullyQualifiedGroupKey;"

    fun detach(index: DexOperandIndex) = index.declared(HELPER).singleOrNull { method ->
        if (method.returnType != "V" || method.parameterTypes.map { it.toString() } != listOf(RECORD, GROUP)) {
            return@singleOrNull false
        }
        val calls = index.code(method).calls
        val ungroup = calls.singleOrNull {
            it.method.definingClass == HELPER && it.method.name == "maybeUngroupWithSections" &&
                it.arguments.drop(1) == listOf(Value.Argument(0), Value.Argument(1))
        } ?: return@singleOrNull false
        calls.any {
            it.address > ungroup.address && it.method.definingClass == RECORD && it.method.name == "setOverrideGroupKey" &&
                it.arguments == listOf(Value.Argument(0), Value.Number(0))
        }
    }

    fun resolve(index: DexOperandIndex) = index.declared(OWNER).singleOrNull { method ->
        if (method.name != "skipGroup" || method.returnType != "Z" ||
            method.parameterTypes.singleOrNull()?.toString() != SBN) return@singleOrNull false
        val code = index.code(method)
        // The publisher membership check must guard the per-notification opt-out.
        code.guards(EXTRA).filterIsInstance<Value.Call>().any { guard ->
            val array = (guard.arguments.firstOrNull() as? Value.Field)?.field
            val publisher = guard.arguments.lastOrNull() as? Value.Call
            guard.method.name == "contains" && array?.definingClass == OWNER && array.type == "[Ljava/lang/String;" &&
                publisher?.method?.definingClass == SBN && publisher.method.name == "getOpPkg" &&
                publisher.arguments.singleOrNull() == Value.Argument(0)
        } && code.calls.any {
            it.method.definingClass == "Landroid/os/Bundle;" && it.method.name == "getBoolean" &&
                it.arguments.drop(1) == listOf(Value.Text(EXTRA), Value.Number(0))
        }
    }
}
