package com.takekazex.hypertweak.hook.rules.quicksearchbox

import android.content.Context
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.dex.DexContractMembers
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Stops Xiaomi Search from fetching its search-engine cloud data.
 *
 * Every cloud dataset (hot words, client data, search engines, …) updates through one
 * `(Context, boolean force) -> boolean` method of the shared versioned-data base, the only one
 * logging both `QSB.BasicVersionableData` and `Failed to update `. It checks the refresh interval
 * (30 minutes for the engine list) unless forced, then downloads and stores the dataset. Only the
 * search-engine dataset, the singleton its static getter returns (`QSB.SearchEngineVersionableData`
 * lock literal), is answered "up to date" without a request; every other dataset updates as usual.
 * Xiaomi Search keeps using its last downloaded engine file, or the copy bundled in its APK
 * (`assets/websearch-default`) when it has none. A side effect: the server can no longer push an
 * engine reset over the user's choice.
 */
object QsbEngineRefreshHooker : StaticHooker() {
    private val settingBlockRefresh by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_QSB_BLOCK_ENGINE_REFRESH, false)
    }

    private const val TAG = "QsbEngineRefresh"
    private const val TARGET = "Xiaomi Search engine cloud refresh"
    private const val DATA_TAG = "QSB.BasicVersionableData"
    private const val UPDATE_FAILED = "Failed to update "
    private const val ENGINE_DATA_LOCK = "QSB.SearchEngineVersionableData"

    private data class Targets(val update: Method, val engineData: Method)

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingBlockRefresh

    override fun onHook() {
        if (hookParam.processName != QsbBrowserHooker.PACKAGE) return
        if (!settingBlockRefresh) {
            DebugLog.hookSkippedDebug(TAG, TARGET, "disabled")
            return
        }
        val apk = hookParam.appInfo?.sourceDir ?: run {
            DebugLog.hookSkipped(TAG, TARGET, "source APK unavailable")
            return
        }
        prepareDexContract("quicksearchbox.engine_refresh", apk, compute = { bridge ->
            val update = bridge.findMethod {
                matcher {
                    returnType(java.lang.Boolean.TYPE)
                    paramTypes(Context::class.java, java.lang.Boolean.TYPE)
                    addUsingString(DATA_TAG, StringMatchType.Equals)
                    addUsingString(UPDATE_FAILED, StringMatchType.Equals)
                }
            }.singleOrNull()?.let { runCatching { it.getMethodInstance(classLoader) }.getOrNull() }?.takeIf(::isUpdate)
            val engineData = bridge.findMethod {
                matcher {
                    paramCount(0)
                    addUsingString(ENGINE_DATA_LOCK, StringMatchType.Equals)
                }
            }.singleOrNull()?.let { runCatching { it.getMethodInstance(classLoader) }.getOrNull() }
                ?.takeIf { update != null && isEngineDataGetter(it, update) }
            if (update != null && engineData != null) Targets(update, engineData) else null
        }, encode = { DexContractMembers.encode("update" to it.update, "engineData" to it.engineData) }, decode = { members ->
            val update = members.method("update").also { require(isUpdate(it)) }
            val engineData = members.method("engineData").also { require(isEngineDataGetter(it, update)) }
            Targets(update, engineData)
        }, install = ::install)
    }

    private fun isUpdate(method: Method): Boolean =
        !Modifier.isStatic(method.modifiers) && method.returnType == java.lang.Boolean.TYPE &&
            method.parameterTypes.contentEquals(arrayOf(Context::class.java, java.lang.Boolean.TYPE))

    /** The static, argument-less getter of a versioned dataset whose class inherits [update]. */
    private fun isEngineDataGetter(method: Method, update: Method): Boolean =
        Modifier.isStatic(method.modifiers) && method.parameterCount == 0 &&
            method.returnType == method.declaringClass && update.declaringClass.isAssignableFrom(method.declaringClass)

    private fun install(targets: Targets) {
        runCatching {
            targets.update.isAccessible = true
            targets.engineData.isAccessible = true
            targets.update.hook {
                before { param ->
                    HookFailurePolicy.open(TAG, TARGET, Unit) {
                        if (!settingBlockRefresh) return@open
                        // The getter returns the existing singleton once the dataset is in use.
                        if (param.thisObject !== targets.engineData.invoke(null)) return@open
                        param.result = true
                        DebugLog.d(TAG, "engine cloud refresh skipped force=${param.args.getOrNull(1)}")
                    }
                }
            }
            DebugLog.hookRegistered(TAG, TARGET)
        }.onFailure { DebugLog.hookFailed(TAG, targets.update.toGenericString(), it) }
    }
}
