package com.takekazex.hypertweak.hook.rules.contentextension

import android.content.Intent
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostContext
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
 * Opens Taplus (传送门) web results in the default browser.
 *
 * Every Taplus landing page and recommendation fallback goes through one static
 * `(String url) -> Intent` factory that wraps the URL as `mibrowser://home?…&web_url=<url>`, a scheme
 * only Xiaomi Browser handles. Its URL-prefix literal identifies it; the returned intent becomes a
 * plain web view of the same URL with its other extras (`activity_resizeable`) untouched.
 */
object TaplusBrowserHooker : StaticHooker() {
    private val settingTaplusDefaultBrowser by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_TAPLUS_DEFAULT_BROWSER, false)
    }

    const val PACKAGE = "com.miui.contentextension"
    private const val TAG = "TaplusBrowser"
    private const val TARGET = "Taplus browser intent"
    internal const val MI_BROWSER_URL_PREFIX = "mibrowser://home?origin=contentextension&web_url="

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingTaplusDefaultBrowser

    override fun onHook() {
        if (hookParam.packageName != PACKAGE) return
        if (!settingTaplusDefaultBrowser) {
            DebugLog.hookSkippedDebug(TAG, TARGET, "disabled")
            return
        }
        val apk = hookParam.appInfo?.sourceDir ?: run {
            DebugLog.hookSkipped(TAG, TARGET, "source APK unavailable")
            return
        }
        prepareDexContract("contentextension.browser_intent", apk, compute = { bridge ->
            bridge.findMethod {
                matcher {
                    returnType(Intent::class.java)
                    paramTypes(String::class.java)
                    addUsingString(MI_BROWSER_URL_PREFIX, StringMatchType.Equals)
                }
            }.toList().let { InliningCallers.unique(it, classLoader, ::isUrlFactory) }
                ?.let { (method, data) -> Target(method, InliningCallers.of(data, classLoader)) }
        }, encode = { DexContractMembers.encode("factory" to it.factory, "callers" to it.callers) }, decode = { members ->
            Target(members.method("factory").also { require(isUrlFactory(it)) }, members.executables("callers"))
        }, install = ::install)
    }

    internal fun isUrlFactory(method: Method): Boolean =
        Modifier.isStatic(method.modifiers) && method.returnType == Intent::class.java &&
            method.parameterTypes.contentEquals(arrayOf(String::class.java))

    private data class Target(val factory: Method, val callers: List<Executable>)

    private fun install(target: Target) {
        val method = target.factory
        runCatching {
            target.callers.forEach(::deoptimize)
            method.isAccessible = true
            deoptimize(method)
            method.hook {
                after { param ->
                    HookFailurePolicy.open(TAG, TARGET, Unit) {
                        if (!settingTaplusDefaultBrowser) return@open
                        val intent = param.result as? Intent ?: return@open
                        val context = HostContext.appContextOrNull ?: return@open
                        DefaultBrowserRedirect.redirect(context, intent)?.let {
                            DebugLog.d(TAG, "Taplus web intent routed browser=$it")
                        }
                    }
                }
            }
            DebugLog.hookRegistered(TAG, TARGET)
        }.onFailure { DebugLog.hookFailed(TAG, method.toGenericString(), it) }
    }
}
