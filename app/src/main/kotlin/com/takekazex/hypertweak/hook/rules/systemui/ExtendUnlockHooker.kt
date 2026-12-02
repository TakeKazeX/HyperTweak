package com.takekazex.hypertweak.hook.rules.systemui

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.cachedPublicMethod
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.CompatibleMethodResolver
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * Repairs Extend Unlock (formerly Smart Lock) on HyperOS.
 *
 * Xiaomi does not modify `KeyguardUpdateMonitor.getUserHasTrust(int)` — on the current baseline it
 * is AOSP's formula verbatim, `!isSimPinSecure() && mUserHasTrust.get(id) && isUnlockingWithBiometricAllowed(true)`.
 * What breaks is the `mUserHasTrust` cache itself, which goes stale so a trust grant never reaches
 * the keyguard.
 *
 * This patches only that failure, and only ever in the safe direction. When the original returns
 * false and neither the SIM-PIN nor the biometric guard explains it, trust is re-derived from lock
 * state — but the override is granted only while a trust agent is actually managing trust for the
 * user (`getUserTrustIsManaged`) and the keyguard is actually on screen (`isKeyguardLocked`), read
 * back from `KeyguardManager.isDeviceSecure`/`isDeviceLocked`. It does not read TrustManagerService's
 * trust set directly. The SIM-PIN and biometric causes of a false result are left alone, so a
 * pending SIM PIN can never be overridden into a trusted state.
 *
 * Unlike HyperTrust, which this is ported from (GPL-3.0), the result is not written back into
 * `mUserHasTrust`. The only other reader of that field is one assistant-visibility check, and a
 * `SparseBooleanArray` write from a getter reachable off the main thread is a race AOSP explicitly
 * asserts against.
 *
 * `getUserHasTrust` is a one-expression method that the bouncer caller may AOT-inline. The bouncer
 * caller is deoptimized before hooking; deoptimizing only the callee cannot restore an inlined call.
 * The getter is recomputed in bursts from the fingerprint listening state, so the derived value is
 * cached per user for [TRUST_CACHE_TTL_MS]. The cache is only ever seeded while the keyguard is
 * showing — an unlocked device never seeds a `true` that could be served across a later lock
 * transition — and is dropped from a `before` hook on `onTrustChanged`, ahead of the platform's own
 * notification loop, so a trust revocation can never read back a stale `true`.
 */
object ExtendUnlockHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingExtendUnlockFix

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingExtendUnlockFix by hookSetting(false) { Preferences.getBoolean(PlatformSettingsKeys.KEY_EXTEND_UNLOCK_FIX, false) }

    private const val TAG = "ExtendUnlock"

    private const val KEYGUARD_UPDATE_MONITOR = "com.android.keyguard.KeyguardUpdateMonitor"
    private const val KEYGUARD_SECURITY_CONTAINER_CONTROLLER =
        "com.android.keyguard.KeyguardSecurityContainerController"
    private const val KEYGUARD_SECURITY_MODE = "com.android.keyguard.KeyguardSecurityModel\$SecurityMode"
    private const val TRUST_CACHE_TTL_MS = 200L

    private const val GMS_PACKAGE = "com.google.android.gms"

    /** The Extend Unlock agent. Not the unrelated `personalsafety` locking agent. */
    private const val GMS_TRUST_AGENT = "com.google.android.gms.auth.trustagent.GoogleTrustAgent"

    private class CachedTrust(val uptimeMs: Long, val trusted: Boolean)

    private val enabled get() = settingExtendUnlockFix

    private val trustCache = generationResource(ConcurrentHashMap<Int, CachedTrust>()) { it.clear() }

    private var contextField: Field? by generationState { null }
    private var isSimPinSecureMethod: Method? by generationState { null }
    private var isUnlockingWithBiometricAllowedMethod: Method? by generationState { null }

    /** `KeyguardUpdateMonitor.getUserTrustIsManaged(int)` — false when no agent manages trust. */
    private var getUserTrustIsManagedMethod: Method? by generationState { null }

    private var isDeviceSecureMethod: Method? by generationState { null }
    private var isDeviceLockedMethod: Method? by generationState { null }

    /** `KeyguardManager.isKeyguardLocked()` — gates the override on the keyguard being on screen. */
    private var isKeyguardLockedMethod: Method? by generationState { null }

    /**
     * Puts GMS's Extend Unlock agent into the enabled trust agent list, which is what actually makes
     * the feature available.
     *
     * HyperOS ships no Trust agents settings screen at all, so there is no way for the user to
     * enable it — `dumpsys trust` lists only Play Services' unrelated locking agent, and GMS reports
     * Extend Unlock as unavailable. The keyguard-side fix above is useless until this is done.
     *
     * Called from SystemUI, which runs as uid system and may write lock settings. The list is
     * persistent system state, so the entry is removed again when the setting is turned off.
     */
    fun syncTrustAgent(context: Context) {
        HookFailurePolicy.open(TAG, "syncTrustAgent", Unit) {
            val wanted = settingExtendUnlockFix
            val lockPatternUtils = "com.android.internal.widget.LockPatternUtils".toClassOrNull()
                ?: return@open
            val instance = lockPatternUtils.getConstructor(Context::class.java).newInstance(context)

            val userId = runCatching {
                android.os.UserHandle::class.java.cachedPublicMethod("myUserId", accessible = false).invoke(null) as? Int
            }.getOrNull() ?: 0

            val enabled = (lockPatternUtils
                .cachedPublicMethod("getEnabledTrustAgents", Int::class.javaPrimitiveType, accessible = false)
                .invoke(instance, userId) as? List<*>)?.filterIsInstance<ComponentName>().orEmpty()

            val agent = ComponentName(GMS_PACKAGE, GMS_TRUST_AGENT)
            val present = enabled.any { it == agent }
            if (present == wanted) return@open

            val next = if (wanted) enabled + agent else enabled.filterNot { it == agent }
            lockPatternUtils
                .cachedPublicMethod("setEnabledTrustAgents", Collection::class.java, Int::class.javaPrimitiveType, accessible = false)
                .invoke(instance, next, userId)
            DebugLog.i(TAG, "${if (wanted) "enabled" else "disabled"} trust agent $agent for user $userId")
        }
    }

    private var liveContext: Context? by generationState { null }

    init {
        hostRecovery(com.takekazex.hypertweak.hook.base.HostRecoveryPhase.CONTENT) { scope ->
            liveContext = scope.context
            syncTrustAgent(scope.context)
        }
    }

    fun refreshSettings() {
        trustCache.clear()
        (liveContext ?: hookParam.appContext)?.let(::syncTrustAgent)
    }

    override fun onHook() {

        val monitor = KEYGUARD_UPDATE_MONITOR.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, KEYGUARD_UPDATE_MONITOR, "class not found")
            return
        }

        contextField = runCatching {
            HostAccess.requireDeclaredField(monitor, "mContext", accessible = true)
        }.getOrNull()
        isSimPinSecureMethod = CompatibleMethodResolver.find(
            monitor, "isSimPinSecure", returnType = Boolean::class.javaPrimitiveType
        )
        isUnlockingWithBiometricAllowedMethod = CompatibleMethodResolver.find(
            monitor,
            "isUnlockingWithBiometricAllowed",
            returnType = Boolean::class.javaPrimitiveType,
            parameterTypes = listOf(Boolean::class.javaPrimitiveType!!)
        )
        getUserTrustIsManagedMethod = CompatibleMethodResolver.find(
            monitor,
            "getUserTrustIsManaged",
            returnType = Boolean::class.javaPrimitiveType,
            parameterTypes = listOf(Int::class.javaPrimitiveType!!)
        )
        if (contextField == null || isSimPinSecureMethod == null ||
            isUnlockingWithBiometricAllowedMethod == null || getUserTrustIsManagedMethod == null
        ) {
            DebugLog.hookSkipped(
                TAG,
                "$KEYGUARD_UPDATE_MONITOR guards",
                "mContext/isSimPinSecure/isUnlockingWithBiometricAllowed/getUserTrustIsManaged not resolved"
            )
            return
        }

        hookGetUserHasTrust(monitor)
        hookOnTrustChanged(monitor)
    }

    private fun hookGetUserHasTrust(monitor: Class<*>) {
        val method = CompatibleMethodResolver.find(
            monitor,
            "getUserHasTrust",
            returnType = Boolean::class.javaPrimitiveType,
            parameterTypes = listOf(Int::class.javaPrimitiveType!!)
        ) ?: run {
            DebugLog.hookSkipped(TAG, "$KEYGUARD_UPDATE_MONITOR#getUserHasTrust(int)", "method not found")
            return
        }

        val bouncerCaller = resolveBouncerTrustCaller(monitor.classLoader)
        if (bouncerCaller == null) {
            DebugLog.hookSkipped(
                TAG,
                "$KEYGUARD_SECURITY_CONTAINER_CONTROLLER#showNextSecurityScreenOrFinish",
                "method not found"
            )
        } else if (deoptimize(bouncerCaller)) {
            DebugLog.i(TAG, "deoptimized bouncer trust caller")
        } else {
            DebugLog.w(TAG, "failed to deoptimize bouncer trust caller; hook may be bypassed by AOT inline")
        }

        runCatching {
            method.hook {
                after { param ->
                    HookFailurePolicy.open(TAG, "getUserHasTrust", Unit) {
                        if (!enabled || param.result == true) return@open
                        val monitorInstance = param.thisObject
                        val userId = param.args.getOrNull(0) as? Int ?: return@open
                        if (!guardsAllowTrust(monitorInstance)) return@open
                        if (resolveTrusted(monitorInstance, userId)) {
                            param.result = true
                        }
                    }
                }
            }
            DebugLog.i(TAG, "hook installed for $KEYGUARD_UPDATE_MONITOR#getUserHasTrust(int)")
        }.onFailure {
            DebugLog.hookFailed(TAG, "$KEYGUARD_UPDATE_MONITOR#getUserHasTrust(int)", it)
        }
    }

    /**
     * The security bouncer is the path used after the user swipes up from the lock screen. Its
     * `showNextSecurityScreenOrFinish` method directly calls `getUserHasTrust`; deoptimizing this
     * caller makes ART dispatch through the hook instead of a previously inlined copy.
     */
    private fun resolveBouncerTrustCaller(classLoader: ClassLoader?): Method? {
        classLoader ?: return null
        return runCatching {
            val controller = Class.forName(
                KEYGUARD_SECURITY_CONTAINER_CONTROLLER,
                false,
                classLoader
            )
            val securityMode = Class.forName(KEYGUARD_SECURITY_MODE, false, classLoader)
            CompatibleMethodResolver.find(
                controller,
                "showNextSecurityScreenOrFinish",
                returnType = Boolean::class.javaPrimitiveType,
                parameterTypes = listOf(
                    Boolean::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                    Boolean::class.javaPrimitiveType!!,
                    securityMode
                )
            )
        }.getOrNull()
    }

    /**
     * Drop the cached trust state *before* the platform propagates the change, so its own
     * `onTrustChanged` notification loop cannot read back a stale cached `true` during a revocation.
     */
    private fun hookOnTrustChanged(monitor: Class<*>) {
        val method = HostSelect.method(monitor) { name("onTrustChanged"); paramCount(5) } ?: run {
            DebugLog.hookSkipped(TAG, "$KEYGUARD_UPDATE_MONITOR#onTrustChanged", "method not found")
            return
        }

        runCatching {
            method.hook {
                before { param ->
                    HookFailurePolicy.open(TAG, "onTrustChanged", Unit) {
                        when (val userId = param.args.getOrNull(2)) {
                            is Int -> trustCache.remove(userId)
                            else -> trustCache.clear()
                        }
                    }
                }
            }
        }.onFailure {
            DebugLog.hookFailed(TAG, "$KEYGUARD_UPDATE_MONITOR#onTrustChanged", it)
        }
    }

    /**
     * True when the original false result can only have come from the stale cache. A SIM PIN or a
     * biometric policy that forbids trust must never be overridden.
     */
    private fun guardsAllowTrust(monitorInstance: Any): Boolean {
        val simPinSecure = isSimPinSecureMethod?.invoke(monitorInstance) as? Boolean ?: return false
        if (simPinSecure) return false
        return isUnlockingWithBiometricAllowedMethod?.invoke(monitorInstance, true) as? Boolean ?: false
    }

    /**
     * Re-derives the trust decision, failing closed at every step. Two gates run ahead of anything
     * cached or granted, each strictly narrowing when the override applies:
     *  - a trust agent must actually be managing trust for this user ([getUserTrustIsManagedMethod]),
     *    so a device with no working Extend Unlock agent is never overridden even inside a timing
     *    window. This is re-checked on every call, ahead of the cache, because it is in-process and
     *    cheap, so a cached `true` is never served once trust management stops.
     *  - the keyguard must actually be on screen ([isKeyguardLockedMethod]). When it is not, the
     *    device is already unlocked, there is no trust decision to make, and — crucially — the cache
     *    is left untouched, so an unlocked device can never seed a `true` served across a later lock.
     */
    private fun resolveTrusted(monitorInstance: Any, userId: Int): Boolean {
        val getUserTrustIsManaged = getUserTrustIsManagedMethod ?: return false
        val trustManaged = getUserTrustIsManaged.invoke(monitorInstance, userId) as? Boolean ?: return false
        if (!trustManaged) return false

        val now = SystemClock.uptimeMillis()
        trustCache[userId]?.let { cached ->
            if (now - cached.uptimeMs < TRUST_CACHE_TTL_MS) return cached.trusted
        }

        val context = contextField?.get(monitorInstance) as? Context ?: return false
        val keyguardManager = context.getSystemService(KeyguardManager::class.java) ?: return false

        val isKeyguardLocked = isKeyguardLockedMethod ?: runCatching {
            HostAccess.requirePublicMethod(KeyguardManager::class.java, "isKeyguardLocked", accessible = true)
        }.getOrNull()?.also { isKeyguardLockedMethod = it } ?: return false
        val isDeviceSecure = isDeviceSecureMethod ?: runCatching {
            KeyguardManager::class.java
                .cachedPublicMethod("isDeviceSecure", Int::class.javaPrimitiveType, accessible = true)
        }.getOrNull()?.also { isDeviceSecureMethod = it } ?: return false
        val isDeviceLocked = isDeviceLockedMethod ?: runCatching {
            KeyguardManager::class.java
                .cachedPublicMethod("isDeviceLocked", Int::class.javaPrimitiveType, accessible = true)
        }.getOrNull()?.also { isDeviceLockedMethod = it } ?: return false

        // Only override, and only seed the cache, while the keyguard is actually showing. A false
        // result here leaves trustCache untouched so an unlocked device can never seed a stale true.
        val keyguardShowing = isKeyguardLocked.invoke(keyguardManager) as? Boolean ?: return false
        if (!keyguardShowing) return false

        // TODO(HyperTweak): isDeviceSecure/isDeviceLocked are binder round-trips run inline on
        // getUserHasTrust's caller. They now only run on a cache miss while the keyguard is showing
        // (rare, at unlock attempts), which greatly reduces the prior ANR exposure; a fully async
        // re-derivation would remove the residual exposure entirely and is left for a later pass.
        val secure = isDeviceSecure.invoke(keyguardManager, userId) as? Boolean ?: return false
        val locked = isDeviceLocked.invoke(keyguardManager, userId) as? Boolean ?: return false
        val trusted = secure && !locked
        trustCache[userId] = CachedTrust(now, trusted)
        return trusted
    }
}
