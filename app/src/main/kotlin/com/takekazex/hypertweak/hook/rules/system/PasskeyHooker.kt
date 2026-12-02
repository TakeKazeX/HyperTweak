package com.takekazex.hypertweak.hook.rules.system

import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import android.widget.CompoundButton
import androidx.core.net.toUri
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.dex.DexFeature
import com.takekazex.hypertweak.hook.base.dex.DexRuntime
import com.takekazex.hypertweak.hook.base.dex.MethodDescriptorCodec
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.platform.ResourceLookup
import com.takekazex.hypertweak.util.platform.StaticFieldWriter
import java.io.File
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.locks.ReentrantLock
import org.luckypray.dexkit.DexKitBridge

/** Cached Security Center default-credential resolution; schema follows the query evidence. */
internal object PasskeySecurityCenterFeature : DexFeature {
    override val id = "securitycenter.passkey"
    override val schema = 1
}

object PasskeyHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingUnlockPasskey

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingUnlockPasskey by hookSetting(false) { Preferences.getBoolean(PlatformSettingsKeys.KEY_UNLOCK_PASSKEY, false) }

    @Volatile private var retired = false
    private val featureEnabled get() = !retired && settingUnlockPasskey
    private class BoundRow(preference: Any, holder: Any) {
        val preference = java.lang.ref.WeakReference(preference)
        val holder = java.lang.ref.WeakReference(holder)
    }
    private val rows = generationMainResource(ArrayList<BoundRow>()) { it.clear() }
    // Switches this generation wired, mapped to the CombiPreference they commit for.
    private val wiredSwitches = generationMainResource(java.util.WeakHashMap<CompoundButton, Any>()) { it.clear() }
    private var bindMethod: Method? by generationState { null }

    fun refreshSettings(): Boolean = HostAccess.onMain {
        val method = bindMethod ?: return@onMain true
        rows.removeAll { it.preference.get() == null || it.holder.get() == null }
        var applied = true
        rows.toList().forEach { row ->
            val preference = row.preference.get() ?: return@forEach
            val holder = row.holder.get() ?: return@forEach
            runCatching { method.invoke(preference, holder) }.onFailure {
                applied = false
                DebugLog.w(TAG, "credential row rebind failed", it)
            }
        }
        applied
    }

    private const val TAG = "HyperPasskey"
    private var fIsInternationalBuildBoolean: Field? by generationState { null }

    private val INTL_LOCK = ReentrantLock(true)
    private val DEPTH = ThreadLocal.withInitial { 0 }
    private val PREV_VALUE = ThreadLocal<Boolean>()

    override fun onPrepareHotReload() {
        retired = true
        refreshSettings()
        DEPTH.remove()
        PREV_VALUE.remove()
    }

    override fun onHook() {
        retired = false
        val packageName = hookParam.packageName

        if (packageName == "system") {
            try {
                hookSystemServer()
            } catch (t: Throwable) {
                DebugLog.e(TAG, "Error hooking system service", t)
            }
            return
        }

        // Initialize IS_INTERNATIONAL_BUILD field if available
        try {
            val buildClass = classLoader.loadClass("miui.os.Build")
            fIsInternationalBuildBoolean = HostAccess.requireDeclaredField(buildClass, "IS_INTERNATIONAL_BUILD", accessible = true)
        } catch (e: Exception) {
            DebugLog.e(TAG, "find IS_INTERNATIONAL_BUILD failed", e)
        }

        val appInfo = hookParam.appInfo ?: return
        val baseDir = appInfo.deviceProtectedDataDir ?: appInfo.dataDir ?: return
        val cacheDir = File(baseDir, "cache")
        val apkPath = appInfo.sourceDir ?: return

        when (packageName) {
            "com.android.settings" -> {
                try {
                    hookSettings(cacheDir, apkPath)
                } catch (t: Throwable) {
                    DebugLog.e(TAG, "Error hooking Settings", t)
                }
            }
            "com.miui.securitycenter" -> {
                try {
                    hookSecurityCenter(apkPath, cacheDir)
                } catch (t: Throwable) {
                    DebugLog.e(TAG, "Error hooking SecurityCenter", t)
                }
            }
            "com.xiaomi.scanner" -> {
                try {
                    hookScanner()
                } catch (t: Throwable) {
                    DebugLog.e(TAG, "Error hooking Scanner", t)
                }
            }
        }
    }

    private fun hookSystemServer() {
        // RequestSession constructor hook
        val cRequestSession = "com.android.server.credentials.RequestSession".toClassOrNull() ?: run { DebugLog.hookSkipped("PasskeyHooker", "com.android.server.credentials.RequestSession", "not found on host"); return }
        val fHybridService = runCatching {
            HostAccess.requireDeclaredField(cRequestSession, "mHybridService", accessible = true)
        }.getOrNull() ?: return

        val aClass = "com.android.server.credentials.RequestSession\$SessionLifetime".toClassOrNull() ?: run { DebugLog.hookSkipped("PasskeyHooker", "com.android.server.credentials.RequestSession\$SessionLifetime", "not found on host"); return }
        val callingAppInfoClass = "android.service.credentials.CallingAppInfo".toClassOrNull() ?: run { DebugLog.hookSkipped("PasskeyHooker", "android.service.credentials.CallingAppInfo", "not found on host"); return }
        
        val constructorRequestSession = runCatching {
            cRequestSession.getDeclaredConstructor(
                Context::class.java, aClass, Any::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!,
                Any::class.java, Any::class.java, String::class.java,
                callingAppInfoClass,
                Set::class.java, android.os.CancellationSignal::class.java, Long::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!
            )
        }.getOrNull()

        // Upstream HyperPasskey: the provider-session factories construct RequestSession state on
        // hot paths; keep them interpreted so compiled callers cannot bypass the constructor hook.
        listOf("com.android.server.credentials.ProviderGetSession",
            "com.android.server.credentials.ProviderCreateSession").forEach { className ->
            className.toClassOrNull()?.declaredMethods?.filter { it.name == "createNewSession" }?.forEach { deoptimize(it) }
                ?: DebugLog.d(TAG, "$className unavailable; skipping createNewSession deoptimization")
        }
        constructorRequestSession?.hook {
            after { param ->
                HookFailurePolicy.open(TAG, "RequestSession#hybridService", Unit) {
                    if (featureEnabled) {
                        fHybridService.set(param.thisObject, "com.google.android.gms/.auth.api.credentials.credman.service.RemoteService")
                    }
                }
            }
        }

        val classIntentFactory = "android.credentials.selection.IntentFactory".toClassOrNull() ?: run { DebugLog.hookSkipped("PasskeyHooker", "android.credentials.selection.IntentFactory", "not found on host"); return }
        val classIntentCreationResultBuilder = "android.credentials.selection.IntentCreationResult\$Builder".toClassOrNull() ?: run { DebugLog.hookSkipped("PasskeyHooker", "android.credentials.selection.IntentCreationResult\$Builder", "not found on host"); return }
        val mGetOemOverrideComponentName = runCatching {
            HostAccess.requireDeclaredMethod(classIntentFactory,
                "getOemOverrideComponentName",
                Context::class.java, classIntentCreationResultBuilder, Int::class.javaPrimitiveType!!, accessible = false)
        }.getOrNull() ?: runCatching {
            HostAccess.requireDeclaredMethod(classIntentFactory,
                "getOemOverrideComponentName",
                Context::class.java, classIntentCreationResultBuilder, accessible = false)
        }.getOrNull()

        mGetOemOverrideComponentName?.hook {
            intercept { chain ->
                if (!featureEnabled) {
                    return@intercept chain.proceed()
                }
                val args = chain.args
                if (args.size >= 2 && args[0] is Context && args[1] != null) {
                    val context = args[0] as Context
                    val intentResultBuilder = args[1]
                    val oemComponentString = "com.google.android.gms/.identitycredentials.ui.CredentialChooserActivity"
                    runCatching {
                        val oemComponentName = ComponentName.unflattenFromString(oemComponentString)
                        if (oemComponentName != null) {
                            val info = context.packageManager.getActivityInfo(
                                oemComponentName,
                                PackageManager.ComponentInfoFlags.of(PackageManager.MATCH_SYSTEM_ONLY.toLong())
                            )
                            var oemComponentEnabled = info.enabled
                            val runtimeComponentEnabledState = context.packageManager.getComponentEnabledSetting(oemComponentName)
                            if (runtimeComponentEnabledState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                                oemComponentEnabled = true
                            } else if (runtimeComponentEnabledState == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                                oemComponentEnabled = false
                            }
                            if (oemComponentEnabled && info.exported) {
                                HookFailurePolicy.open("HyperPasskey", "set OEM UI package", Unit) {
                                    val setOemUiPackageNameMethod = HostAccess.requirePublicMethod(intentResultBuilder.javaClass, "setOemUiPackageName", String::class.java, accessible = false)
                                    setOemUiPackageNameMethod.invoke(intentResultBuilder, oemComponentName.packageName)

                                    val oemUiUsageStatusClass = "android.credentials.selection.IntentCreationResult\$OemUiUsageStatus".toClass()
                                    val successValue = HostAccess.requirePublicField(oemUiUsageStatusClass, "SUCCESS", accessible = false).get(null)
                                    val setOemUiUsageStatusMethod = HostAccess.requirePublicMethod(intentResultBuilder.javaClass, "setOemUiUsageStatus", oemUiUsageStatusClass, accessible = false)
                                    setOemUiUsageStatusMethod.invoke(intentResultBuilder, successValue)
                                }
                                return@intercept oemComponentName
                            }
                        }
                    }.onFailure { t ->
                        DebugLog.e(TAG, "Failed to override oem CredMan UI component", t)
                    }
                }
                chain.proceed()
            }
        }
    }

    private fun hookSettings(cacheDir: File, apkPath: String) {
        val defaultCombinedPickerClass = "com.android.settings.applications.credentials.DefaultCombinedPicker".toClassOrNull()
        // Every flip target is deoptimized to match upstream HyperPasskey. Compiled code still
        // re-reads the static IS_INTERNATIONAL_BUILD field, so this is cheap insurance, not a known fix.
        defaultCombinedPickerClass?.let { HostSelect.method(it) {
            name("setDefaultKey")
            params(String::class.java)
        } }?.also { deoptimize(it) }?.hook {
            intercept { chain ->
                handleIsInternationalBuild(chain)
            }
        }

        val defaultCombinedPreferenceControllerClass = "com.android.settings.applications.credentials.DefaultCombinedPreferenceController".toClassOrNull()
        val credentialManagerClass = "android.credentials.CredentialManager".toClassOrNull()
        if (defaultCombinedPreferenceControllerClass != null && credentialManagerClass != null) {
            HostSelect.method(defaultCombinedPreferenceControllerClass) {
                name("getCombinedProviderInfos")
                params(credentialManagerClass, Int::class.javaPrimitiveType!!)
            }?.also { deoptimize(it) }?.hook {
                intercept { chain ->
                    handleIsInternationalBuild(chain)
                }
            }
        }

        fun resolveListener(cacheOnly: Boolean) = DexRuntime.resolveClasses(
            cacheDir = cacheDir,
            apkPath = apkPath,
            classLoader = classLoader,
            cacheOnly = cacheOnly,
            logMissingQueries = !cacheOnly,
            queries = mapOf("OnCombiPreferenceClickListener" to { bridge ->
                val onLeftSideClickedMatcher = org.luckypray.dexkit.query.matchers.MethodMatcher.create()
                    .name("onLeftSideClicked")
                    .paramCount(0)
                    .returnType(Void.TYPE)
                    .addInvoke(org.luckypray.dexkit.query.matchers.MethodMatcher.create()
                        .declaredClass("com.android.settings.applications.credentials.CombinedProviderInfo")
                        .name("launchSettingsActivityIntent")
                        .paramTypes(Context::class.java, CharSequence::class.java, CharSequence::class.java,
                            Int::class.javaPrimitiveType!!)
                        .returnType(Boolean::class.javaPrimitiveType!!))
                
                bridge.findClass(org.luckypray.dexkit.query.FindClass.create()
                    .searchPackages("com.android.settings.applications.credentials")
                    .matcher(org.luckypray.dexkit.query.matchers.ClassMatcher.create().methods(
                        org.luckypray.dexkit.query.matchers.MethodsMatcher.create().add(onLeftSideClickedMatcher)
                    ))
                ).singleOrNull()?.name
            }),
            validators = mapOf("OnCombiPreferenceClickListener" to { type ->
                type.declaredMethods.count { it.name == "onLeftSideClicked" &&
                    it.parameterCount == 0 && it.returnType == Void.TYPE } == 1
            })
        )["OnCombiPreferenceClickListener"]
        val installListener = { listenerClass: Class<*> ->
            HostSelect.method(listenerClass) {
                name("onLeftSideClicked")
                noParams()
            }?.also { deoptimize(it) }?.hook {
                intercept { chain ->
                    handleIsInternationalBuild(chain)
                }
            }
            Unit
        }
        // Same install-thread rule as the SecurityCenter targets: replay the cache, scan off-thread.
        resolveListener(cacheOnly = true)?.let(installListener)
            ?: prepareDexTargets(name = "passkey.combi_listener", resolve = { resolveListener(cacheOnly = false) }, install = installListener)

        hookSettingsActivityLaunchFallback()
        hookCombiPreferenceSwitchCommit()
    }

    /**
     * The 密码和账号 rows launch the provider's declared settings activity through
     * `CombinedProviderInfo.launchSettingsActivityIntent`. On this baseline almost every
     * provider declares none (GMS's credential XML has no `settingsActivity` and its
     * autofill fallback points at a manifest-disabled page; Edge/Authenticator declare
     * nothing), so the intent is null and the tap silently does nothing. This hook keeps
     * the original behaviour but falls back to a reachable target when it fails:
     * GMS goes to its Password Manager activity, everything else to the app-details page.
     */
    private fun hookSettingsActivityLaunchFallback() {
        val combinedProviderInfoClass = "com.android.settings.applications.credentials.CombinedProviderInfo".toClassOrNull() ?: run { DebugLog.hookSkipped("PasskeyHooker", "com.android.settings.applications.credentials.CombinedProviderInfo", "not found on host"); return }
        HostSelect.method(combinedProviderInfoClass) {
            name("launchSettingsActivityIntent")
            params(Context::class.java, CharSequence::class.java, CharSequence::class.java, Int::class.javaPrimitiveType!!)
        }?.hook {
            intercept { chain ->
                if (!featureEnabled) return@intercept chain.proceed()
                val args = chain.args
                val context = args.getOrNull(0) as? Context
                val packageName = args.getOrNull(1)?.toString()
                val userId = (args.getOrNull(3) as? Int) ?: -1
                if (context == null || packageName.isNullOrEmpty() || userId < 0) {
                    return@intercept chain.proceed()
                }
                // GMS's declared settings activity is the disabled autofill page on
                // domestic builds, so redirect straight to the Password Manager.
                if (packageName == "com.google.android.gms") {
                    val passwordManager = Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_DEFAULT)
                        setComponent(
                            ComponentName(
                                packageName,
                                "com.google.android.gms.credential.manager.PasswordManagerActivity"
                            )
                        )
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (tryStartActivityAsUser(context, passwordManager, userId)) {
                        return@intercept true
                    }
                }
                val original = try {
                    chain.proceed() as? Boolean ?: false
                } catch (_: Throwable) {
                    false
                }
                if (!original) {
                    // Provider declared no settings activity (or it cannot be started).
                    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = "package:$packageName".toUri()
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (tryStartActivityAsUser(context, details, userId)) {
                        return@intercept true
                    }
                }
                original
            }
        }
    }

    private fun tryStartActivityAsUser(context: Context, intent: Intent, userId: Int): Boolean {
        return runCatching {
            // Context#startActivityAsUser and UserHandle#of are @hide; resolve by name.
            val userHandle = HostAccess.requirePublicMethod(UserHandle::class.java, "of", Int::class.javaPrimitiveType!!, accessible = false).invoke(null, userId)
            HostAccess.requirePublicMethod(context.javaClass, "startActivityAsUser", Intent::class.java, UserHandle::class.java, accessible = false)
                .invoke(context, intent, userHandle)
        }.isSuccess
    }

    /**
     * `CombiPreference` only attaches its commit listener (`onCheckChanged` ->
     * `setEnabledProviders`) when the row widget is a `miuix.slidingwidget.widget.SlidingSwitch`.
     * On OS4 the expressive settings theme uses a `MaterialSwitch` instead, so toggling the
     * switch only flips the local `mChecked` state (the super class's own listener) and the
     * enable/disable never reaches the CredentialManager — the switch reverts on rebind.
     * This hook wires the real listener onto any non-SlidingSwitch widget after the bind.
     */
    private fun hookCombiPreferenceSwitchCommit() {
        val combiPreferenceClass =
            "com.android.settings.applications.credentials.CredentialManagerPreferenceController\$CombiPreference".toClassOrNull() ?: return
        val preferenceViewHolderClass = "androidx.preference.PreferenceViewHolder".toClassOrNull() ?: run { DebugLog.hookSkipped("PasskeyHooker", "androidx.preference.PreferenceViewHolder", "not found on host"); return }
        val bind = HostSelect.method(combiPreferenceClass) {
            name("onBindViewHolder")
            params(preferenceViewHolderClass)
        } ?: return
        bindMethod = bind
        bind.hook {
            after { param ->
                HookFailurePolicy.open(TAG, "CombiPreference#onBindViewHolder switch wiring", Unit) {
                    val holder = param.args.getOrNull(0) ?: return@open
                    rows.removeAll { it.preference.get() == null || it.holder.get() == null || it.holder.get() === holder }
                    rows += BoundRow(param.thisObject, holder)
                    if (featureEnabled) wireCombiPreferenceSwitch(param.thisObject, holder)
                    else unwireCombiPreferenceSwitch(param.thisObject, holder)
                }
            }
        }
    }

    /** The row's non-SlidingSwitch widget; the native SlidingSwitch path already commits. */
    private fun findRowSwitch(preference: Any, viewHolder: Any): CompoundButton? {
        val itemView = runCatching {
            HostAccess.requirePublicField(viewHolder.javaClass, "itemView", accessible = false).get(viewHolder) as? View
        }.getOrNull()
        if (itemView == null) {
            DebugLog.d(TAG, "credential row switch skipped: no itemView")
            return null
        }
        val context = runCatching {
            HostAccess.requirePublicMethod(preference.javaClass, "getContext", accessible = false).invoke(preference) as? Context
        }.getOrNull()
        if (context == null) {
            DebugLog.d(TAG, "credential row switch skipped: no context")
            return null
        }
        var switchId = ResourceLookup.identifier(context, "switchWidget", "id", "com.android.settings")
        if (switchId == 0) {
            switchId = ResourceLookup.identifier(context, "switchWidget", "id", "com.android.settingslib")
        }
        if (switchId == 0) {
            DebugLog.d(TAG, "credential row switch skipped: switchWidget id not found")
            return null
        }
        val switch = itemView.findViewById<View>(switchId) as? CompoundButton
        if (switch == null) {
            DebugLog.d(TAG, "credential row switch skipped: widget not a CompoundButton id=$switchId")
            return null
        }
        return switch.takeUnless { it.javaClass.name == "miuix.slidingwidget.widget.SlidingSwitch" }
    }

    private fun switchField(preference: Any): Field? = runCatching {
        HostAccess.requireDeclaredField(preference.javaClass, "mSwitch", accessible = true)
    }.getOrNull()

    /**
     * Detaches [switch] from the row it was wired for, including that row's `mSwitch` link. Only
     * called right after a bind: `PrimarySwitchPreference.onBindViewHolder` has already replaced
     * our click listener with its own, so the listener itself is left alone.
     */
    private fun releaseSwitch(switch: CompoundButton) {
        val owner = wiredSwitches.remove(switch) ?: return
        switchField(owner)?.let { field -> if (field.get(owner) === switch) field.set(owner, null) }
    }

    /** Disabled or retired: the row returns to the host's own (non-committing) switch handling. */
    private fun unwireCombiPreferenceSwitch(preference: Any?, viewHolder: Any?) {
        if (preference == null || viewHolder == null) return
        findRowSwitch(preference, viewHolder)?.let(::releaseSwitch)
    }

    private fun wireCombiPreferenceSwitch(preference: Any?, viewHolder: Any?) {
        if (preference == null || viewHolder == null) {
            DebugLog.d(TAG, "credential row switch skipped pref=${preference != null} vh=${viewHolder != null}")
            return
        }
        val switch = findRowSwitch(preference, viewHolder) ?: return

        val listenerField = runCatching {
            HostAccess.requireDeclaredField(preference.javaClass, "mOnClickListener", accessible = true)
        }.getOrNull()
        if (listenerField == null) {
            DebugLog.d(TAG, "credential row switch skipped: no mOnClickListener field")
            return
        }
        val onCheckChanged = runCatching {
            HostAccess.requireDeclaredMethod(listenerField.type,
                "onCheckChanged",
                preference.javaClass,
                Boolean::class.javaPrimitiveType!!, accessible = false)
        }.getOrNull()
        if (onCheckChanged == null) {
            DebugLog.d(TAG, "credential row switch skipped: no onCheckChanged method in ${listenerField.type.name}")
            return
        }
        val checkedField = runCatching {
            HostAccess.requireDeclaredField(preference.javaClass, "mChecked", accessible = true)
        }.getOrNull()

        // A recycled holder may still carry the previous row's commit target.
        if (wiredSwitches[switch] !== preference) releaseSwitch(switch)

        // Commit only user clicks (upstream HyperPasskey's Android 17 fix). A checked-change
        // listener also fires for programmatic setChecked — the host's rebind of a recycled row and
        // the state sync below — and would enable or disable a provider nobody touched.
        switch.setOnClickListener {
            val listener = listenerField.get(preference) ?: return@setOnClickListener
            val checked = switch.isChecked
            val accepted = runCatching {
                onCheckChanged.invoke(listener, preference, checked) as? Boolean ?: true
            }.onFailure { DebugLog.w(TAG, "credential provider toggle failed", it) }.getOrDefault(true)
            if (!accepted) {
                // Provider limit reached: revert exactly like the native SlidingSwitch path.
                checkedField?.setBoolean(preference, false)
                switch.isChecked = false
            }
        }
        wiredSwitches[switch] = preference
        // Native binding publishes only a SlidingSwitch here; publishing this widget lets the
        // controller's later CombiPreference.setChecked reach the visible switch.
        switchField(preference)?.set(preference, switch)
        runCatching {
            HostAccess.requireDeclaredMethod(preference.javaClass, "maybeUpdateContentDescription", accessible = true)
                .invoke(preference)
        }.onFailure { DebugLog.d(TAG, "credential row content description unavailable: $it") }

        // AOSP builds the rows before the controller refreshes mEnabledPackageNames, and the
        // controller's own sync (`setAvailableServices` -> `mPrefs.setChecked`) only reaches
        // rows already registered in `mPrefs`; on this build that left the rows stuck at their
        // initial (off) state even though the provider is enabled. Force the switch to the
        // controller's authoritative state at every bind so the rows always reflect reality.
        val listener = listenerField.get(preference) ?: return
        val controller = runCatching {
            HostAccess.requireDeclaredField(listener.javaClass, "this\$0", accessible = true).get(listener)
        }.getOrNull()
        val packageName = runCatching {
            HostAccess.requireDeclaredField(listener.javaClass, "val\$packageName", accessible = true).get(listener) as? String
        }.getOrNull()
        if (controller != null && packageName != null && checkedField != null) {
            val enabledNamesField = runCatching {
                HostAccess.requireDeclaredField(controller.javaClass, "mEnabledPackageNames", accessible = true)
            }.getOrNull()
            if (enabledNamesField != null) {
                val enabled = runCatching {
                    (enabledNamesField.get(controller) as? Set<*>)?.contains(packageName) == true
                }.getOrDefault(false)
                if (checkedField.getBoolean(preference) != enabled || switch.isChecked != enabled) {
                    checkedField.setBoolean(preference, enabled)
                    switch.isChecked = enabled
                }
            }
        } else if (checkedField != null && switch.isChecked != checkedField.getBoolean(preference)) {
            switch.isChecked = checkedField.getBoolean(preference)
        }
    }

    private fun hookSecurityCenter(apkPath: String, cacheDir: File) {
        // The default-credential writers moved between SecurityCenter builds (from
        // `com.miui.securitycenter.Application` to `com.miui.securitycenter.service.CacheService`
        // on the current OS4 device build, with R8-renamed `(String,int)` helpers), so resolve
        // them by shape instead of by class: a helper that reads a resource and writes
        // Settings.Secure, plus the wrapper that calls it with the setting names. Only the two
        // wrappers are cached; they are what the hooks target.
        // Cache replay installs synchronously; a cold cache scans on the preparation worker, never on
        // the install thread (this query cost 0.2-1.0 s of main-thread time at a cold process start).
        fun resolve(cacheOnly: Boolean) = DexRuntime.resolve(
            feature = PasskeySecurityCenterFeature,
            apkPath = apkPath,
            cacheDir = cacheDir,
            cacheOnly = cacheOnly,
            cacheEmpty = false,
            compute = { session ->
                session.dexKit { bridge -> resolveSecurityCenterTargets(bridge) }
                    ?: throw IllegalStateException("DexKit session unavailable")
            },
            decode = { values, fromCache -> decodeSecurityCenterTargets(values, fromCache) },
        )
        val install = { targets: SecurityCenterTargets ->
            installSecurityCenterTarget("autofill-service", targets.autofill)
            installSecurityCenterTarget("credential", targets.credential)
        }
        resolve(cacheOnly = true)?.let(install)
            ?: prepareDexTargets(name = PasskeySecurityCenterFeature.id, resolve = { resolve(cacheOnly = false) }, install = install)
    }

    /** Runs inside the shared bridge; only descriptors leave the session. */
    private fun resolveSecurityCenterTargets(bridge: DexKitBridge): Map<String, String> {
        val mSetStringResourceConfigIfNeed = runCatching {
            bridge.findMethod(org.luckypray.dexkit.query.FindMethod.create()
                .matcher(org.luckypray.dexkit.query.matchers.MethodMatcher.create()
                    .addInvoke("Landroid/content/res/Resources;->getString(I)Ljava/lang/String;")
                    .addInvoke("Landroid/provider/Settings\$Secure;->putString(Landroid/content/ContentResolver;Ljava/lang/String;Ljava/lang/String;)Z")
                )).singleOrNull()
        }.getOrNull()

        val mConfigForAutofillService = if (mSetStringResourceConfigIfNeed != null) {
            runCatching {
                bridge.findMethod(org.luckypray.dexkit.query.FindMethod.create()
                    .matcher(org.luckypray.dexkit.query.matchers.MethodMatcher.create()
                        .addEqString("autofill_service")
                        .addInvoke(mSetStringResourceConfigIfNeed.descriptor)
                    )).singleOrNull()
            }.getOrNull()
        } else null

        val mSetStringArrayResourceConfigIfNeed = runCatching {
            bridge.findMethod(org.luckypray.dexkit.query.FindMethod.create()
                .matcher(org.luckypray.dexkit.query.matchers.MethodMatcher.create()
                    .addInvoke("Landroid/content/res/Resources;->getStringArray(I)[Ljava/lang/String;")
                    .addInvoke("Landroid/provider/Settings\$Secure;->putString(Landroid/content/ContentResolver;Ljava/lang/String;Ljava/lang/String;)Z")
                )).singleOrNull()
        }.getOrNull()

        val mSetDefaultConfigForAutofillAndCredentialManager = if (mSetStringArrayResourceConfigIfNeed != null) {
            runCatching {
                bridge.findMethod(org.luckypray.dexkit.query.FindMethod.create()
                    .matcher(org.luckypray.dexkit.query.matchers.MethodMatcher.create()
                        .usingEqStrings("credential_service", "credential_service_primary")
                        .addInvoke(mSetStringArrayResourceConfigIfNeed.descriptor)
                    )).singleOrNull()
            }.getOrNull()
        } else null

        fun descriptor(data: org.luckypray.dexkit.result.MethodData?): String {
            if (data == null) return ""
            return runCatching {
                MethodDescriptorCodec.descriptor(data.getMethodInstance(classLoader))
            }.onFailure {
                DebugLog.w(TAG, "securitycenter target did not materialize: ${data.descriptor}", it)
            }.getOrDefault("")
        }

        return buildMap {
            descriptor(mConfigForAutofillService).takeIf { it.isNotEmpty() }?.let { put("autofill", it) }
            descriptor(mSetDefaultConfigForAutofillAndCredentialManager)
                .takeIf { it.isNotEmpty() }?.let { put("credential", it) }
        }
    }

    private fun decodeSecurityCenterTargets(
        values: Map<String, String>,
        fromCache: Boolean,
    ): SecurityCenterTargets? {
        var failed = false
        fun method(key: String): Method? {
            val descriptor = values[key].orEmpty()
            if (descriptor.isEmpty()) return null
            val resolved = MethodDescriptorCodec.method(descriptor, classLoader)
            if (resolved == null) {
                failed = true
                DebugLog.w(TAG, "securitycenter cached target $key did not materialize")
            }
            return resolved
        }
        val targets = SecurityCenterTargets(method("autofill"), method("credential"))
        // A stale cache must scan again; a fresh scan keeps whichever wrapper survived.
        return if (failed && fromCache) null else targets
    }

    private fun installSecurityCenterTarget(label: String, method: Method?) {
        if (method == null) {
            DebugLog.w(TAG, "securitycenter $label default write not found")
            return
        }
        runCatching {
            deoptimize(method)
            method.hook {
                intercept { chain ->
                    if (featureEnabled) {
                        null
                    } else {
                        chain.proceed()
                    }
                }
            }
            DebugLog.i(TAG, "securitycenter $label default write blocked")
        }.onFailure { t ->
            DebugLog.e(TAG, "securitycenter $label hook failed", t)
        }
    }

    private data class SecurityCenterTargets(val autofill: Method?, val credential: Method?)

    private fun hookScanner() {
        val iClass = "com.xiaomi.scanner.module.code.utils.bean.MiFiDoBean".toClassOrNull()
        if (iClass != null) {
            HookFailurePolicy.open("HyperPasskey", "hook scanner package name", Unit) {
                val aMethod = HostAccess.requireDeclaredMethod(iClass, "getAppPackageName", accessible = false)
                aMethod.hook {
                    intercept { chain ->
                        if (featureEnabled) {
                            ""
                        } else {
                            chain.proceed()
                        }
                    }
                }
            }
        }
    }

    /** Cached reflective `proceed()` handle; the chain type is a fixed framework class. */
    private var chainMethod: Method? by generationState { null }

    /**
     * Invoke `chain.proceed()` without re-resolving the Method on every interception (this runs in
     * system_server), unwrapping `InvocationTargetException` so the hooked frame sees the original
     * failure instead of the reflective wrapper.
     */
    private fun proceedChain(chain: Any): Any? {
        val chainClass = chain.javaClass
        val cached = chainMethod
        val method = if (cached != null && cached.declaringClass == chainClass) {
            cached
        } else {
            HostAccess.requirePublicMethod(chainClass, "proceed", accessible = false).also { chainMethod = it }
        }
        return try {
            method.invoke(chain)
        } catch (e: java.lang.reflect.InvocationTargetException) {
            throw e.targetException ?: e
        }
    }

    private fun handleIsInternationalBuild(chain: Any): Any? {
        if (fIsInternationalBuildBoolean == null || !featureEnabled) {
            return proceedChain(chain)
        }
        INTL_LOCK.lock()
        try {
            val depth = DEPTH.get() ?: 0
            if (depth == 0) {
                val prev = fIsInternationalBuildBoolean?.getBoolean(null) ?: false
                PREV_VALUE.set(prev)
                if (!prev) {
                    fIsInternationalBuildBoolean?.let { StaticFieldWriter.setBoolean(it, true) }
                }
            }
            DEPTH.set(depth + 1)
            try {
                return proceedChain(chain)
            } finally {
                val d = (DEPTH.get() ?: 0) - 1
                if (d == 0) {
                    val prev = PREV_VALUE.get()
                    PREV_VALUE.remove()
                    DEPTH.remove()
                    if (prev != null) {
                        fIsInternationalBuildBoolean?.let { StaticFieldWriter.setBoolean(it, prev) }
                    }
                } else {
                    DEPTH.set(d)
                }
            }
        } finally {
            INTL_LOCK.unlock()
        }
    }

}
