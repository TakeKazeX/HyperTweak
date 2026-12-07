package com.takekazex.hypertweak.hook.rules.flip

import android.content.ComponentName
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.FlipSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.PlatformLevel
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * system_server half of "all apps on the outer screen" (FlipHome half: [FlipHomeAllAppsHooker]).
 *
 * While folded, `InterceptActivityController.isInterceptListUnCheckFold(ComponentName)` decides
 * whether an activity is intercepted (the "unfold to continue" path) instead of running on the outer
 * screen. All seven callers go through it. It checks, in order: the shell command policy, the app's
 * own `miui.continuity.policy` property, the cloud intercept lists, the cloud/local allow lists, and
 * finally intercepts every remaining app when dialog continuity is enabled. Only that last default
 * answer is changed: inside this method `isDialogContinuityEnabled()` reads false, so an unlisted app
 * is allowed. Explicit intercepts from the command, the app or the cloud stay native.
 *
 * The controller ships in `miui-appcompat.appcontinuity.jar`, which `MiuiAppContinuityLoader.init`
 * adds to the services class loader through `MiuiStubRegistry.loadJar` during service collection.
 * At boot that happens after this hooker installs, so installation then waits for `loadJar` to
 * return that jar (`init` itself is small enough to be inlined; `loadJar` is synchronized and
 * large). Hooks stay installed while the switch is off and gate per call, so a change applies
 * without a reboot.
 */
internal object FlipInterceptHooker : StaticHooker() {
    private const val TAG = "FlipIntercept"
    private const val CONTROLLER = "com.android.server.wm.InterceptActivityController"
    private const val STUB_REGISTRY = "com.miui.base.MiuiStubRegistry"
    private const val CONTINUITY_JAR = "/miui-appcompat.appcontinuity.jar"
    private const val COMPAT_UTILS = "android.appcompat.ApplicationCompatUtilsImpl"

    private val enabled by hookSetting(false) {
        Preferences.getBoolean(FlipSettingsKeys.KEY_OUTER_SCREEN_ALL_APPS, false)
    }

    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled(): Boolean = enabled

    /** Set only while this thread is inside the decision method. */
    private val deciding = ThreadLocal<Boolean>()
    @Volatile private var installed = false

    override fun onHook() {
        if (!PlatformLevel.isOs4) return
        if (CONTROLLER.toClassOrNull() != null) {
            install("present")
            return
        }
        val loadJar = STUB_REGISTRY.toClassOrNull()?.declaredMethods?.singleOrNull {
            it.name == "loadJar" && Modifier.isStatic(it.modifiers) && it.returnType == ClassLoader::class.java &&
                it.parameterTypes.contentEquals(arrayOf(String::class.java, Boolean::class.javaPrimitiveType, ClassLoader::class.java))
        } ?: run {
            DebugLog.hookSkipped(TAG, "$STUB_REGISTRY#loadJar", "signature not found")
            return
        }
        loadJar.hook("flip_continuity_jar_loaded") {
            after { param ->
                val path = param.args[0] as? String ?: return@after
                if (param.result != null && path.endsWith(CONTINUITY_JAR)) {
                    HookFailurePolicy.open(TAG, "continuity jar loaded", Unit) { install("after continuity jar load") }
                }
            }
        }
        DebugLog.d(TAG, "waiting for the continuity jar")
    }

    @Synchronized
    private fun install(boundary: String) {
        if (installed || generationRetired) return
        val controller = CONTROLLER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, CONTROLLER, "not found $boundary")
            return
        }
        val decide = controller.declaredMethods.singleOrNull(::isDecision) ?: run {
            DebugLog.hookSkipped(TAG, "$CONTROLLER#isInterceptListUnCheckFold", "signature not found")
            return
        }
        val dialogContinuity = COMPAT_UTILS.toClassOrNull()?.declaredMethods?.singleOrNull {
            it.name == "isDialogContinuityEnabled" && !Modifier.isStatic(it.modifiers) &&
                it.parameterCount == 0 && it.returnType == Boolean::class.javaPrimitiveType
        } ?: run {
            DebugLog.hookSkipped(TAG, "$COMPAT_UTILS#isDialogContinuityEnabled", "signature not found")
            return
        }
        installed = true
        // The flag read is small enough to be inlined into the decision method.
        if (!deoptimize(decide)) DebugLog.w(TAG, "decision method stays optimized")
        decide.hook("flip_intercept_decision") {
            intercept { chain ->
                if (!enabled || generationRetired) return@intercept chain.proceed()
                val outer = deciding.get()
                deciding.set(true)
                try {
                    chain.proceed()
                } finally {
                    if (outer == null) deciding.remove() else deciding.set(outer)
                }
            }
        }
        dialogContinuity.hook("flip_dialog_continuity") {
            intercept { chain ->
                if (deciding.get() == true && enabled && !generationRetired) false else chain.proceed()
            }
        }
        DebugLog.hookRegistered(TAG, "outer-screen default intercept ready ($boundary)")
    }

    private fun isDecision(method: Method): Boolean =
        method.name == "isInterceptListUnCheckFold" && !Modifier.isStatic(method.modifiers) &&
            method.returnType == Boolean::class.javaPrimitiveType &&
            method.parameterTypes.contentEquals(arrayOf(ComponentName::class.java))
}
