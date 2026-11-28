package com.takekazex.hypertweak.hook.rules.mishare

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
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.MethodMatcher
import com.takekazex.hypertweak.hook.rules.shared.InliningCallers
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Opens links received over Mi Share in the default browser, under the default browser's icon.
 *
 * The receiver marks a link share with the Xiaomi Browser package, then its open-intent builder
 * pins `VIEW <url>` to that package and asks a static `(Context, Intent) -> Boolean` availability
 * check whether it resolves. When Xiaomi Browser is missing the builder replaces the link with a
 * `market://details?id=…` download page and the URL is lost. Re-targeting the intent inside that
 * check, only while the builder runs, keeps the original URL in both cases: the check then passes
 * and the builder returns the same intent object. The receive card and notification take their
 * icon from `TapData`'s package icon loader, which loads the default browser's icon instead for a
 * received item marked with a Xiaomi Browser package.
 */
object MiShareBrowserHooker : StaticHooker() {
    private val settingMiShareDefaultBrowser by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_MISHARE_DEFAULT_BROWSER, false)
    }

    const val PACKAGE = "com.miui.mishare.connectivity"
    private const val TAG = "MiShareBrowser"
    private const val TARGET = "Mi Share link intent"
    private const val TAP_DATA = "com.miui.mishare.tap.TapData"
    private const val TAP_RECV_DATA = "com.miui.mishare.tap.TapRecvData"
    private const val FILE_INFO_ARRAY = "[Lcom.miui.mishare.file.FileInfo;"
    private const val MISHARE_TASK = "com.miui.mishare.MiShareTask"
    private const val GET_APPLICATION_ICON =
        "Landroid/content/pm/PackageManager;->getApplicationIcon(Ljava/lang/String;)Landroid/graphics/drawable/Drawable;"

    private data class Targets(
        val builder: Method, val availability: Method, val iconLoader: Method?,
        /** Callers of the availability check, and two levels of icon-loader callers (through `w`/`<init>`). */
        val callers: List<Executable>,
    )

    /** Builder nesting on this thread; the availability check is re-targeted only inside it. */
    private val building = ThreadLocal<IntArray>()

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingMiShareDefaultBrowser

    override fun onHook() {
        if (hookParam.packageName != PACKAGE) return
        if (!settingMiShareDefaultBrowser) {
            DebugLog.hookSkippedDebug(TAG, TARGET, "disabled")
            return
        }
        val apk = hookParam.appInfo?.sourceDir ?: run {
            DebugLog.hookSkipped(TAG, TARGET, "source APK unavailable")
            return
        }
        prepareDexContract("mishare.browser_link", apk, compute = { bridge ->
            val builder = builder(bridge) ?: return@prepareDexContract null
            val availability = availability(bridge) ?: return@prepareDexContract null
            val icon = iconLoader(bridge)
            val callers = (InliningCallers.of(availability.second, classLoader) +
                icon?.second?.let { InliningCallers.of(it, classLoader, depth = 2) }.orEmpty()).distinct()
            Targets(builder.first, availability.first, icon?.first, callers)
        }, encode = {
            DexContractMembers.encode("builder" to it.builder, "availability" to it.availability, "icon" to it.iconLoader,
                "callers" to it.callers)
        }, decode = { members ->
            val builder = members.method("builder").also { require(isBuilder(it)) }
            val availability = members.method("availability").also { require(isAvailability(it)) }
            val icon = members.optionalMethod("icon")?.also { require(isIconLoader(it)) }
            Targets(builder, availability, icon, members.executables("callers"))
        }, install = ::install)
    }

    private fun builder(bridge: DexKitBridge) = bridge.findMethod {
        matcher {
            returnType(Intent::class.java)
            addUsingString("tap_share_extendParam", StringMatchType.Equals)
            addUsingString("open more than one file!", StringMatchType.Equals)
        }
    }.toList().let { InliningCallers.unique(it, classLoader, ::isBuilder) }

    private fun availability(bridge: DexKitBridge) = bridge.findMethod {
        matcher {
            returnType(Boolean::class.javaPrimitiveType!!)
            paramTypes(Context::class.java, Intent::class.java)
            addUsingString("is intent available: ", StringMatchType.Equals)
        }
    }.toList().let { InliningCallers.unique(it, classLoader, ::isAvailability) }

    private fun iconLoader(bridge: DexKitBridge) = bridge.findMethod {
        matcher {
            declaredClass(TAP_DATA, StringMatchType.Equals)
            returnType(Void.TYPE)
            paramTypes(Context::class.java, String::class.java)
            addInvoke(MethodMatcher.create().descriptor(GET_APPLICATION_ICON))
        }
    }.toList().let { InliningCallers.unique(it, classLoader, ::isIconLoader) }

    private fun isBuilder(method: Method): Boolean =
        Modifier.isStatic(method.modifiers) && method.returnType == Intent::class.java &&
            method.parameterTypes.map { it.name } == listOf(
                Context::class.java.name, FILE_INFO_ARRAY, TAP_RECV_DATA, MISHARE_TASK, "boolean", "boolean",
            )

    private fun isAvailability(method: Method): Boolean =
        Modifier.isStatic(method.modifiers) && method.returnType == Boolean::class.javaPrimitiveType &&
            method.parameterTypes.contentEquals(arrayOf(Context::class.java, Intent::class.java))

    private fun isIconLoader(method: Method): Boolean =
        !Modifier.isStatic(method.modifiers) && method.declaringClass.name == TAP_DATA &&
            method.returnType == Void.TYPE &&
            method.parameterTypes.contentEquals(arrayOf(Context::class.java, String::class.java))

    private fun install(targets: Targets) {
        targets.callers.forEach(::deoptimize)
        hook(targets.builder, "open-intent builder") {
            intercept { chain ->
                val depth = building.get() ?: IntArray(1).also(building::set)
                depth[0]++
                try {
                    chain.proceed()
                } finally {
                    if (--depth[0] <= 0) building.remove()
                }
            }
        }
        hook(targets.availability, "link availability check") {
            before { param ->
                HookFailurePolicy.open(TAG, "link availability check", Unit) {
                    if (!settingMiShareDefaultBrowser || (building.get()?.get(0) ?: 0) <= 0) return@open
                    val context = param.args.getOrNull(0) as? Context ?: return@open
                    val intent = param.args.getOrNull(1) as? Intent ?: return@open
                    DefaultBrowserRedirect.redirect(context, intent)?.let {
                        DebugLog.d(TAG, "received link routed browser=$it")
                    }
                }
            }
        }
        val iconLoader = targets.iconLoader ?: run {
            DebugLog.hookSkipped(TAG, "received link icon", "unique TapData icon loader not found")
            return
        }
        val recvData = runCatching { Class.forName(TAP_RECV_DATA, false, classLoader) }.getOrNull() ?: run {
            DebugLog.hookSkipped(TAG, "received link icon", "TapRecvData unavailable")
            return
        }
        hook(iconLoader, "received link icon") {
            before { param ->
                HookFailurePolicy.open(TAG, "received link icon", Unit) {
                    if (!settingMiShareDefaultBrowser || !recvData.isInstance(param.thisObject)) return@open
                    val context = param.args.getOrNull(0) as? Context ?: return@open
                    val packageName = param.args.getOrNull(1) as? String ?: return@open
                    if (packageName !in DefaultBrowserRedirect.XIAOMI_BROWSERS) return@open
                    val browser = DefaultBrowserRedirect.defaultBrowser(context) ?: return@open
                    param.args[1] = browser
                }
            }
        }
    }

    private fun hook(method: Method, label: String, callbacks: com.takekazex.hypertweak.hook.base.HookFactory.() -> Unit) {
        runCatching {
            method.isAccessible = true
            deoptimize(method)
            method.hook(block = callbacks)
            DebugLog.hookRegistered(TAG, label)
        }.onFailure { DebugLog.hookFailed(TAG, method.toGenericString() + " ($label)", it) }
    }
}
