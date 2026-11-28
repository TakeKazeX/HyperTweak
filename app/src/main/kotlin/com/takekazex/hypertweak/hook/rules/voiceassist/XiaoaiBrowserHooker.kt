package com.takekazex.hypertweak.hook.rules.voiceassist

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
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType
import com.takekazex.hypertweak.hook.rules.shared.InliningCallers
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Opens Super XiaoAi web links in the default browser.
 *
 * Two `(String url) -> Intent` factories pin Xiaomi Browser:
 * - screen recognition: the bubble click action wraps the URL as `mibrowser://home?…&web_url=`
 *   and sets the Xiaomi Browser package;
 * - recommendation cards (and the home H5 board): a static factory builds `VIEW <url>` with the
 *   Xiaomi Browser package and never names the `mibrowser` scheme.
 * Screen-recognition bubbles may also arrive with a ready-made intent URI that never passes the
 * factory, so the bubble's own `(String uri) -> Intent` parser (the instance method with the
 * `&innerApp=true` and `parseUri error ` literals) is rewritten too; it is what the open action
 * checks for availability and starts.
 * The classes are obfuscated and renamed across versions, so each is identified by its literals
 * and exact shape and must be unique; any one missing leaves that path native.
 */
object XiaoaiBrowserHooker : StaticHooker() {
    private val settingScreen by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_XIAOAI_SCREEN_DEFAULT_BROWSER, false)
    }
    private val settingRecommend by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_XIAOAI_RECOMMEND_DEFAULT_BROWSER, false)
    }

    private const val PACKAGE = "com.miui.voiceassist"
    private const val TAG = "XiaoaiBrowser"
    private const val TARGET = "XiaoAi browser intents"
    private const val XIAOMI_BROWSER = "com.android.browser"
    private const val MI_BROWSER_URL_PREFIX = "mibrowser://home?origin=contentextension&web_url="
    private const val INNER_APP_SUFFIX = "&innerApp=true"
    private const val PARSE_URI_ERROR = "parseUri error "

    private data class Targets(
        val screen: Method?, val screenCallers: List<Executable>,
        val recommend: Method?, val recommendCallers: List<Executable>,
        val screenAction: Method?,
    )

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingScreen || settingRecommend

    override fun onHook() {
        if (hookParam.packageName != PACKAGE) return
        if (!isFeatureEnabled()) {
            DebugLog.hookSkippedDebug(TAG, TARGET, "disabled")
            return
        }
        val apk = hookParam.appInfo?.sourceDir ?: run {
            DebugLog.hookSkipped(TAG, TARGET, "source APK unavailable")
            return
        }
        prepareDexContract("voiceassist.browser_intents", apk, compute = { bridge ->
            val screen = screenFactory(bridge)
            val recommend = recommendFactory(bridge)
            Targets(
                screen?.first, screen?.second?.let { InliningCallers.of(it, classLoader) }.orEmpty(),
                recommend?.first, recommend?.second?.let { InliningCallers.of(it, classLoader) }.orEmpty(),
                screenActionParser(bridge),
            ).takeIf { it.screen != null || it.recommend != null || it.screenAction != null }
        }, encode = {
            DexContractMembers.encode("screen" to it.screen, "screenCallers" to it.screenCallers,
                "recommend" to it.recommend, "recommendCallers" to it.recommendCallers, "screenAction" to it.screenAction)
        }, decode = { members ->
            val screen = members.optionalMethod("screen")?.also { require(isUrlFactory(it)) }
            val recommend = members.optionalMethod("recommend")?.also { require(isUrlFactory(it) && Modifier.isStatic(it.modifiers)) }
            val screenAction = members.optionalMethod("screenAction")?.also { require(isActionParser(it)) }
            require(screen != null || recommend != null || screenAction != null)
            Targets(screen, members.executables("screenCallers"), recommend, members.executables("recommendCallers"), screenAction)
        }, install = ::install)
    }

    private fun screenFactory(bridge: DexKitBridge) = bridge.findMethod {
        matcher {
            returnType(Intent::class.java)
            paramTypes(String::class.java)
            addUsingString(MI_BROWSER_URL_PREFIX, StringMatchType.Equals)
            addUsingString(XIAOMI_BROWSER, StringMatchType.Equals)
        }
    }.toList().let { InliningCallers.unique(it, classLoader, ::isUrlFactory) }

    private fun recommendFactory(bridge: DexKitBridge) = bridge.findMethod {
        matcher {
            returnType(Intent::class.java)
            paramTypes(String::class.java)
            addUsingString(XIAOMI_BROWSER, StringMatchType.Equals)
            addUsingString(Intent.ACTION_VIEW, StringMatchType.Equals)
        }
    }.toList().let { InliningCallers.unique(it, classLoader) { m -> isUrlFactory(m) && Modifier.isStatic(m.modifiers) } }

    private fun screenActionParser(bridge: DexKitBridge): Method? = bridge.findMethod {
        matcher {
            returnType(Intent::class.java)
            paramTypes(String::class.java)
            addUsingString(INNER_APP_SUFFIX, StringMatchType.Equals)
            addUsingString(PARSE_URI_ERROR, StringMatchType.Equals)
        }
    }.toList().let { InliningCallers.unique(it, classLoader, ::isActionParser) }?.first

    private fun isActionParser(method: Method): Boolean = isUrlFactory(method) && !Modifier.isStatic(method.modifiers)

    private fun isUrlFactory(method: Method): Boolean =
        method.returnType == Intent::class.java && method.parameterTypes.contentEquals(arrayOf(String::class.java))

    private fun install(targets: Targets) {
        targets.screen?.let { targets.screenCallers.forEach(::deoptimize); hookFactory(it, "screen recognition") { settingScreen } }
            ?: DebugLog.hookSkipped(TAG, "screen recognition browser intent", "unique factory not found")
        targets.recommend?.let { targets.recommendCallers.forEach(::deoptimize); hookFactory(it, "recommendation cards") { settingRecommend } }
            ?: DebugLog.hookSkipped(TAG, "recommendation browser intent", "unique factory not found")
        targets.screenAction?.let { hookFactory(it, "screen recognition action") { settingScreen } }
            ?: DebugLog.hookSkipped(TAG, "screen recognition action intent", "unique parser not found")
    }

    private fun hookFactory(method: Method, label: String, enabled: () -> Boolean) {
        runCatching {
            method.isAccessible = true
            deoptimize(method)
            method.hook {
                after { param ->
                    HookFailurePolicy.open(TAG, label, Unit) {
                        if (!enabled()) return@open
                        val intent = param.result as? Intent ?: return@open
                        val context = HostContext.appContextOrNull ?: return@open
                        val browser = DefaultBrowserRedirect.redirect(context, intent)
                        if (browser != null) DebugLog.d(TAG, "$label web intent routed browser=$browser")
                        else DebugLog.d(TAG, "$label intent kept native scheme=${intent.scheme} " +
                            "host=${intent.data?.host} package=${intent.`package` ?: intent.component?.packageName} action=${intent.action}")
                    }
                }
            }
            DebugLog.hookRegistered(TAG, label)
        }.onFailure { DebugLog.hookFailed(TAG, method.toGenericString(), it) }
    }
}
