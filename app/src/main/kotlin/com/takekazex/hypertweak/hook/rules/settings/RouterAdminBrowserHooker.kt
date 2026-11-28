package com.takekazex.hypertweak.hook.rules.settings

import android.content.Context
import android.content.Intent
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.dex.DexContractMembers
import com.takekazex.hypertweak.hook.rules.shared.DefaultBrowserRedirect
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import org.luckypray.dexkit.query.enums.StringMatchType
import com.takekazex.hypertweak.hook.rules.shared.InliningCallers
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Opens Wi-Fi details' "Manage Xiaomi router" page in the default browser.
 *
 * `XiaomiRouterUtils.showManageRouter` builds `VIEW http://<gateway>` and passes it through a
 * static `(Context, Intent) -> Intent` helper. On CN builds that helper pins Xiaomi Browser; on
 * international builds it walks a browser list and falls back to Chrome. Its two package literals
 * identify it; the returned intent is re-targeted only while it is a Xiaomi-pinned web view.
 */
object RouterAdminBrowserHooker : StaticHooker() {
    private val settingRouterAdminDefaultBrowser by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_ROUTER_ADMIN_DEFAULT_BROWSER, false)
    }

    private const val TAG = "RouterAdminBrowser"
    private const val PACKAGE = "com.android.settings"
    private const val TARGET = "manage-router browser intent"

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingRouterAdminDefaultBrowser

    override fun onHook() {
        if (hookParam.processName != PACKAGE) return
        if (!settingRouterAdminDefaultBrowser) {
            DebugLog.hookSkippedDebug(TAG, TARGET, "disabled")
            return
        }
        val apk = hookParam.appInfo?.sourceDir ?: run {
            DebugLog.hookSkipped(TAG, TARGET, "source APK unavailable")
            return
        }
        prepareDexContract("settings.router_admin_browser", apk, compute = { bridge ->
            bridge.findMethod {
                matcher {
                    returnType(Intent::class.java)
                    paramTypes(Context::class.java, Intent::class.java)
                    addUsingString("com.android.browser", StringMatchType.Equals)
                    addUsingString("com.android.chrome", StringMatchType.Equals)
                }
            }.toList().let { InliningCallers.unique(it, classLoader, ::isBrowserPackageHelper) }
                ?.let { (method, data) -> Target(method, InliningCallers.of(data, classLoader)) }
        }, encode = { DexContractMembers.encode("helper" to it.helper, "callers" to it.callers) }, decode = { members ->
            Target(members.method("helper").also { require(isBrowserPackageHelper(it)) }, members.executables("callers"))
        }, install = ::install)
    }

    internal fun isBrowserPackageHelper(method: Method): Boolean =
        Modifier.isStatic(method.modifiers) && method.returnType == Intent::class.java &&
            method.parameterTypes.contentEquals(arrayOf(Context::class.java, Intent::class.java))

    private data class Target(val helper: Method, val callers: List<Executable>)

    private fun install(target: Target) {
        val method = target.helper
        runCatching {
            target.callers.forEach(::deoptimize)
            method.isAccessible = true
            deoptimize(method)
            method.hook {
                after { param ->
                    HookFailurePolicy.open(TAG, TARGET, Unit) {
                        if (!settingRouterAdminDefaultBrowser) return@open
                        val context = param.args.getOrNull(0) as? Context ?: return@open
                        val intent = param.result as? Intent ?: return@open
                        DefaultBrowserRedirect.redirect(context, intent)?.let {
                            DebugLog.d(TAG, "router admin page routed browser=$it")
                        }
                    }
                }
            }
            DebugLog.hookRegistered(TAG, TARGET)
        }.onFailure { DebugLog.hookFailed(TAG, method.toGenericString(), it) }
    }
}
