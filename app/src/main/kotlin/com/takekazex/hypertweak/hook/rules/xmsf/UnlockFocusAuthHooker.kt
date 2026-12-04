package com.takekazex.hypertweak.hook.rules.xmsf

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.os.Bundle
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Unlocks XMSF focus authentication at AuthSession's error dispatch.
 *
 * Older hosts expose a no-argument success method. Newer hosts inline success into
 * AuthManager.innerAuth, so reproduce its verified Bundle and callback contract instead.
 * Targets are selected by unique signatures and field types, including split_auth classes.
 * The switch owns hook installation through the shared runtime-settings lifecycle.
 */
object UnlockFocusAuthHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingXmsfUnlockFocusAuth

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingXmsfUnlockFocusAuth by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_XMSF_UNLOCK_FOCUS_AUTH, false)
    }

    private const val TAG = "UnlockFocusAuth"
    private const val AUTH_SESSION = "com.xiaomi.xms.auth.AuthSession"
    private const val AUTH_ERROR = "com.xiaomi.xms.auth.AuthError"

    private class Targets(
        val errorDispatch: Method,
        val success: Method?,
        val errorCode: Field,
        val request: Field?,
        val callback: Field?,
        val deliver: Method?
    )

    override fun onHook() {
        val targets = resolveTargets() ?: run {
            DebugLog.hookSkipped(TAG, AUTH_SESSION, "auth session targets not resolved")
            return
        }

        // Deoptimize so ART cannot AOT-inline the error dispatch past the hook.
        HookFailurePolicy.open("UnlockFocusAuth", "deoptimize error dispatch", Unit) { deoptimize(targets.errorDispatch) }

        targets.errorDispatch.hook {
            before { param ->
                HookFailurePolicy.open(TAG, "AuthSession error dispatch", Unit) {
                    if (!settingXmsfUnlockFocusAuth) {
                        return@open
                    }
                    val error = param.args[0] ?: return@open
                    val session = param.thisObject
                    val success = targets.success
                    if (success != null) {
                        targets.errorCode.setInt(error, 0)
                        param.result = success.invoke(session)
                    } else {
                        val request = checkNotNull(targets.request).get(session) as? Bundle ?: return@open
                        val result = Bundle().apply {
                            putInt("result_code", 0)
                            putString("result_msg", "Auth is successful")
                            putBundle("result_auth_params", request)
                        }
                        val receiver = checkNotNull(targets.callback).get(session)
                        // Native success supports synchronous callers without a callback.
                        if (receiver != null) checkNotNull(targets.deliver).invoke(receiver, result)
                        param.result = result
                    }
                }
            }
        }
        DebugLog.i(TAG, "HOOK_OK AuthSession error dispatch forced to success")
    }

    private fun resolveTargets(): Targets? {
        val session = runCatching {
            Class.forName(AUTH_SESSION, false, classLoader)
        }.getOrNull() ?: return null
        val error = runCatching {
            Class.forName(AUTH_ERROR, false, classLoader)
        }.getOrNull() ?: return null

        val errorDispatch = session.declaredMethods.filter {
            Modifier.isPublic(it.modifiers) && Modifier.isFinal(it.modifiers) &&
                it.parameterCount == 1 && it.returnType == Bundle::class.java &&
                it.parameterTypes[0] == error
        }.singleOrNull() ?: return null

        val successes = session.declaredMethods.filter {
            Modifier.isPublic(it.modifiers) && Modifier.isFinal(it.modifiers) &&
                it.parameterCount == 0 && it.returnType == Bundle::class.java
        }
        if (successes.size > 1) return null
        val success = successes.singleOrNull()
        var request: Field? = null
        var callback: Field? = null
        var deliver: Method? = null
        if (success == null) {
            request = session.declaredFields.filter {
                !Modifier.isStatic(it.modifiers) && it.type == Bundle::class.java
            }.singleOrNull() ?: return null
            val callbackType = Class.forName(
                "com.xiaomi.xms.auth.IAuthServiceCallback", false, classLoader
            )
            callback = session.declaredFields.filter {
                !Modifier.isStatic(it.modifiers) && it.type == callbackType
            }.singleOrNull() ?: return null
            deliver = callbackType.declaredMethods.filter {
                it.returnType == Void.TYPE &&
                    it.parameterTypes.toList() == listOf(Bundle::class.java)
            }.singleOrNull() ?: return null
            request.isAccessible = true
            callback.isAccessible = true
        }

        val errorCode = error.declaredFields.filter {
            it.type == Int::class.javaPrimitiveType
        }.singleOrNull() ?: return null
        errorCode.isAccessible = true

        // The static helper `c(AuthSession, int, String)` builds an AuthError and calls the error
        // dispatch; if ART inlined the dispatch into it, calls through this path would bypass the
        // hook. Deoptimize it too when present.
        session.declaredMethods.filter {
            Modifier.isStatic(it.modifiers) && it.parameterCount == 3 &&
                it.parameterTypes[0] == session &&
                it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                it.parameterTypes[2] == String::class.java &&
                it.returnType == Bundle::class.java
        }.singleOrNull()?.let { helper ->
            HookFailurePolicy.open("UnlockFocusAuth", "deoptimize helper", Unit) { deoptimize(helper) }
        }

        return Targets(errorDispatch, success, errorCode, request, callback, deliver)
    }
}
