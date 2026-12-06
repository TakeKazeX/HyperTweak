package com.takekazex.hypertweak.hook.rules.flip

import android.content.pm.LauncherActivityInfo
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.dex.DexContractMembers
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.FlipSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.PlatformLevel

/**
 * FlipHome half of "all apps on the outer screen": every launcher activity counts as allowed when
 * FlipHome builds the list of apps that can be added to the outer screen. The system_server half,
 * which stops the fold interception from blocking those apps, is [FlipInterceptHooker].
 *
 * Before the filter runs, the packages of the activities it is about to check are added to the
 * package allow set. Every other reader of that set (whether a package may be added, whether a
 * recent task may stay on the outer screen) then sees them too. FlipHome's own block lists are
 * checked first by the host and stay native.
 *
 * The set and the "can add" map are the host's own state, so a disable cannot remove entries in
 * place. Instead, the first allow-list load after a switch change (and the first one of each
 * module generation) runs the host's full refresh, which clears the sets and the map and rebuilds
 * them from the service. FlipHome loads the allow list whenever its app settings page opens, so a
 * change shows there without restarting FlipHome. The hook stays installed while off for that
 * reason.
 */
internal object FlipHomeAllAppsHooker : StaticHooker() {
    private const val TAG = "FlipHomeAllApps"

    private val enabled by hookSetting(false) {
        Preferences.getBoolean(FlipSettingsKeys.KEY_OUTER_SCREEN_ALL_APPS, false)
    }

    /** The switch value the lists were last rebuilt for in this generation; null before the first load. */
    @Volatile private var applied: Boolean? = null

    override fun onHook() {
        if (!PlatformLevel.isOs4) return
        val apk = hookParam.appInfo?.sourceDir ?: return
        prepareDexTargets(TAG, resolve = {
            DexRuntime.resolve(
                feature = FlipHomeAllAppsContract,
                apkPath = apk,
                cacheDir = dexCacheDirectory,
                compute = { FlipHomeAllAppsContract.resolve(DexRuntime.operands(apk)) },
                decode = { values, _ -> DexContractMembers(values, classLoader) },
            )
        }) { members ->
            val loader = members.method("loader")
            val packages = members.field("packages").apply { isAccessible = true }
            val filter = members.method("filter")
            val reload = members.method("reload").apply { isAccessible = true }
            loader.hook("fliphome_allow_list_loader") {
                before { param ->
                    if (generationRetired) return@before
                    val now = enabled
                    if (applied == now) return@before
                    // Set first: the refresh calls this loader again.
                    applied = now
                    HookFailurePolicy.open(TAG, "allow list refresh", Unit) {
                        reload.invoke(param.thisObject)
                        DebugLog.i(TAG, "outer-screen allow list rebuilt allApps=$now")
                    }
                }
            }
            filter.hook("fliphome_valid_apps_filter") {
                before { param ->
                    if (!enabled || generationRetired) return@before
                    HookFailurePolicy.open(TAG, "filter.before", Unit) {
                        @Suppress("UNCHECKED_CAST")
                        val allowed = packages.get(param.thisObject) as? MutableSet<Any?> ?: return@open
                        (param.args[0] as? List<*>)?.forEach { info ->
                            (info as? LauncherActivityInfo)?.componentName?.packageName?.let(allowed::add)
                        }
                    }
                }
            }
            DebugLog.hookRegistered(TAG, "outer-screen allow list ready")
        }
    }
}
