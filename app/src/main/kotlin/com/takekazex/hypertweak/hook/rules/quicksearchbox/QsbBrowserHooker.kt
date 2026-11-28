package com.takekazex.hypertweak.hook.rules.quicksearchbox

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.Browser
import androidx.core.net.toUri
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.dex.DexContractMembers
import com.takekazex.hypertweak.hook.rules.shared.DefaultBrowserRedirect
import com.takekazex.hypertweak.hook.rules.shared.InliningCallers
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Opens Xiaomi Search (QSB) web searches in the default browser.
 *
 * Every web search QSB hands to a browser (search box, hot words, H5 results, `ACTION_SEARCH`)
 * ends in one static `(Context, Intent, String url, String query, HashMap trackMap)` launcher. It
 * receives the engine URL already filled with the query and wraps it as an `ACTION_SEARCH` for
 * Xiaomi Browser's full-search activity, which no other browser accepts. Its full-search class and
 * `urlTemp` extra literals identify it. Before it runs, an HTTP(S) URL opens as a plain web view in
 * the default browser instead, keeping QSB's selected engine. Xiaomi Browser as the default
 * browser, a non-web URL or a failed start keeps the host launcher. QSB's AI search goes to its
 * own AI activity and never reaches this launcher, so it stays native.
 */
object QsbBrowserHooker : StaticHooker() {
    private val settingQsbDefaultBrowser by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_QSB_DEFAULT_BROWSER, false)
    }

    const val PACKAGE = "com.android.quicksearchbox"
    private const val TAG = "QsbBrowser"
    private const val TARGET = "Xiaomi Search browser launcher"
    private const val FULL_SEARCH_ACTIVITY = "com.android.browser.fullsearch.FullSearchActivity"
    private const val URL_TEMPLATE_EXTRA = "urlTemp"

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingQsbDefaultBrowser

    override fun onHook() {
        if (hookParam.processName != PACKAGE) return
        if (!settingQsbDefaultBrowser) {
            DebugLog.hookSkippedDebug(TAG, TARGET, "disabled")
            return
        }
        val apk = hookParam.appInfo?.sourceDir ?: run {
            DebugLog.hookSkipped(TAG, TARGET, "source APK unavailable")
            return
        }
        prepareDexContract("quicksearchbox.browser_launcher", apk, compute = { bridge ->
            bridge.findMethod {
                matcher {
                    returnType(Void.TYPE)
                    paramTypes(Context::class.java, Intent::class.java, String::class.java, String::class.java, HashMap::class.java)
                    addUsingString(FULL_SEARCH_ACTIVITY, StringMatchType.Equals)
                    addUsingString(URL_TEMPLATE_EXTRA, StringMatchType.Equals)
                }
            }.toList().let { InliningCallers.unique(it, classLoader, ::isLauncher) }?.first
        }, encode = { DexContractMembers.encode("launcher" to it) }, decode = { members ->
            members.method("launcher").also { require(isLauncher(it)) }
        }, install = ::install)
    }

    internal fun isLauncher(method: Method): Boolean =
        Modifier.isStatic(method.modifiers) && method.returnType == Void.TYPE &&
            method.parameterTypes.contentEquals(
                arrayOf(Context::class.java, Intent::class.java, String::class.java, String::class.java, HashMap::class.java),
            )

    private fun install(method: Method) {
        runCatching {
            method.isAccessible = true
            method.hook {
                before { param ->
                    HookFailurePolicy.open(TAG, TARGET, Unit) {
                        if (!settingQsbDefaultBrowser) return@open
                        val context = param.args.getOrNull(0) as? Context ?: return@open
                        val url = (param.args.getOrNull(2) as? String)?.trim() ?: return@open
                        if (openInDefaultBrowser(context, url)) param.result = null
                    }
                }
            }
            DebugLog.hookRegistered(TAG, TARGET)
        }.onFailure { DebugLog.hookFailed(TAG, method.toGenericString(), it) }
    }

    private fun openInDefaultBrowser(context: Context, url: String): Boolean {
        if (!DefaultBrowserRedirect.isHttpUrl(url)) {
            DebugLog.d(TAG, "search kept native: not a web URL scheme=${url.substringBefore(':')}")
            return false
        }
        val uri = url.toUri()
        val browser = DefaultBrowserRedirect.defaultBrowserFor(context, uri)
        if (browser == null || browser in DefaultBrowserRedirect.XIAOMI_BROWSERS) {
            DebugLog.d(TAG, "search kept native: default browser=$browser")
            return false
        }
        val intent = Intent(Intent.ACTION_VIEW, uri)
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(browser)
            // Lets the browser reuse one tab for repeated searches from QSB, as Xiaomi Browser does.
            .putExtra(Browser.EXTRA_APPLICATION_ID, context.packageName)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }
            .onSuccess { DebugLog.d(TAG, "search routed browser=$browser host=${uri.host}") }
            .onFailure { DebugLog.w(TAG, "default browser start failed browser=$browser; keeping Xiaomi Search", it) }
            .isSuccess
    }
}
