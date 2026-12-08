package com.takekazex.hypertweak.hook.rules.system

import com.takekazex.hypertweak.hook.preferences.PowerButtonPrefs
import com.takekazex.hypertweak.hook.base.GenerationInputs
import com.takekazex.hypertweak.hook.base.cachedPublicMethod
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.settings.contract.BottomCornerAction
import com.takekazex.hypertweak.settings.contract.BottomCornerActions
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.provider.Settings
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Method
import com.takekazex.hypertweak.hook.base.SystemServerStartupRetry
import com.takekazex.hypertweak.util.ignoreFailure

/**
 * Repairs the platform state that keeps long-press power from reaching the assistant selected in
 * Settings → 默认应用 → 默认数字助理应用 (AOSP's `android.app.role.ASSISTANT`).
 *
 * ## What HyperOS changed
 *
 * AOSP keeps two values in step:
 * - `Settings.Secure.assistant` — the assistant *component*, which is what
 *   `AssistUtils.getAssistComponentForUser()` returns and what SystemUI actually launches;
 * - `Settings.Secure.voice_interaction_service` — the active voice-interaction service, which
 *   `AssistUtils.getActiveServiceComponentName()` reports.
 *
 * AOSP's `VoiceInteractionManagerService$RoleObserver` writes **both** whenever the ASSISTANT role
 * changes: the role holder's `VoiceInteractionService` when that service declares `supportsAssist`
 * and a recognition service, otherwise the role holder's `ACTION_ASSIST` *activity*.
 *
 * HyperOS keeps XiaoAI as the voice-interaction service and never aligns it with the role.
 * Verified on OS4.0.0.30: role holder = `com.google.android.googlequicksearchbox`,
 * `assistant` = `...GsaVoiceInteractionService`, active service =
 * `com.miui.voiceassist/...AssistInteractionService`. `AssistManager` (SystemUI) then takes its
 * broken branch — it treats the assistant component as launchable and does
 * `assistIntent.setComponent(getAssistComponentForUser()); startActivity(...)` — which for a
 * *service* component cannot work:
 *
 * ```
 * ActivityStarterImpl: Error: Activity class {.../GsaVoiceInteractionService} does not exist.
 * ```
 *
 * ## What this hooker does
 *
 * While the power button or a custom bottom corner invokes the default assistant, it applies AOSP's own alignment — the
 * one `RoleObserver` would have applied:
 *
 * - when the role holder declares a usable `VoiceInteractionService` (its voice-interaction
 *   metadata resolves, `supportsAssist` is true and it names a recognition service), both
 *   `assistant` **and** `voice_interaction_service` are set to that service. `AssistManager` then
 *   finds `getAssistComponentForUser() == getActiveServiceComponentName()` and takes the session
 *   branch, so the assistant's real voice session starts (Gemini / Assistant UI), not a bare
 *   activity;
 * - otherwise `assistant` is set to the role holder's `ACTION_ASSIST` activity and
 *   `voice_interaction_service` is left alone, which is AOSP's representation for an assistant
 *   that is not a voice-interaction service.
 *
 * An earlier revision always wrote the activity form. It made the launch "succeed", but through
 * `AssistManager`'s bare `startActivity` branch, which opens the Google app's assist gateway
 * instead of engaging the assistant — so the second form above is now preferred whenever the
 * service is usable.
 *
 * The previous values are saved in secure settings and restored as soon as the action is no longer
 * the default assistant, so this is not a one-way change to global settings.
 *
 * The hooker installs no framework hooks; it aligns state and keeps it aligned by observing the
 * settings AOSP itself rewrites. Everything it touches outside the public SDK
 * (`ActivityThread.getSystemContext`, `RoleManager.getRoleHoldersAsUser`,
 * `Context.startActivityAsUser`, `VoiceInteractionServiceInfo`,
 * `IVoiceInteractionManagerService`) goes through reflection because the module is compiled
 * against the public stub jar.
 */
object DefaultAssistantHooker : StaticHooker() {
    /** Installs no method hook by design: it aligns a setting and observes it; initializeSettings reports failures. */
    override val expectsHooks = false

    // Published on settings acceptance; hook callbacks perform no storage reads.
    private val settingPowerButtonAction by hookSetting(PlatformSettingsKeys.POWER_BUTTON_ACTION_DISABLED) { PowerButtonPrefs.powerButtonAction() }

    override val hookerName = "DefaultAssistant"

    private const val SCOPE = "DefaultAssistant"
    private const val ROLE_ASSISTANT = "android.app.role.ASSISTANT"
    private const val SETTING_ASSISTANT = "assistant"
    private const val SETTING_VOICE_SERVICE = "voice_interaction_service"
    private const val ACTION_VOICE_INTERACTION_SERVICE = "android.service.voice.VoiceInteractionService"

    /** `Context.VOICE_INTERACTION_MANAGER_SERVICE`; the Binder name has no underscore. */
    private const val SERVICE_VOICE_INTERACTION = "voiceinteraction"

    /**
     * Flags for loading a `VoiceInteractionService`'s `ServiceInfo`. `GET_META_DATA` is required or
     * `loadXmlMetaData` returns null. The other two bits are the `@hide`
     * `MATCH_KNOWN_PACKAGES | MATCH_INSTANT` the framework's own lookup
     * (`VoiceInteractionServiceInfo#getServiceInfoOrThrow`) passes; kept numerically because they
     * are not in the public SDK.
     */
    private const val VOICE_SERVICE_INFO_FLAGS =
        PackageManager.GET_META_DATA or 0x00080000 or 0x00040000

    /** Preference slots holding what this hooker overwrote, so the change can be undone. */
    // Recorded originals live in Settings.Secure, not Preferences: this hooker runs in
    // system_server, where Preferences writes do not reliably persist. See SecureSettingStore.
    private const val BACKUP_ASSISTANT = SecureSettingStore.ASSISTANT
    private const val BACKUP_VOICE = SecureSettingStore.VOICE_INTERACTION_SERVICE

    /** The component `AssistManager` should launch for the selected assistant. */
    data class Target(
        val packageName: String,
        /** The assistant's `ACTION_ASSIST` activity, when it declares one. */
        val activity: ComponentName?,
        /** The assistant's `VoiceInteractionService`, when it declares one. */
        val voiceService: ComponentName?
    )

    // Also installed from hook callbacks (alignment requests), which reach a retiring generation
    // until its handles are replaced; the generation registration refuses those.
    @Volatile private var settingObserver: GenerationInputs.Registration? = null

    private val startupRetry = SystemServerStartupRetry(
        scope = SCOPE,
        action = {
            initializeSettings(logFailure = false)
        }
    )

    override fun onHook() {
        if (!initializeSettings(logFailure = true)) startupRetry.schedule()
    }

    override fun onPrepareHotReload() {
        // The settings observer is a generation registration, released before this runs.
        startupRetry.cancel()
    }

    /**
     * Brings the assistant setting in line with the current power-button action: aligned while the
     * action is the default assistant, restored otherwise. Safe to call repeatedly.
     */
    fun applyAlignment() {
        if (generationRetired) return
        if (!initializeSettings(logFailure = true)) startupRetry.schedule()
    }

    private fun applyAlignmentInternal(logFailure: Boolean): Boolean {
        if (!SystemServiceReadiness.contentReady()) return false
        val context = systemContext() ?: return false
        return runCatching {
            if (isTempAssistantLeaseActive(context)) {
                DebugLog.d(SCOPE, "temporary bottom-corner assistant session active; deferring alignment")
                return@runCatching true
            }
            if (isDefaultAssistantAction()) align(context) else restore()
            true
        }.onFailure {
            if (logFailure || SystemServiceReadiness.contentReady()) {
                DebugLog.w(SCOPE, "could not align the assistant setting", it)
            } else {
                DebugLog.d(SCOPE, "assistant setting alignment still waiting for system services")
            }
        }.getOrDefault(false)
    }

    /** True when `AssistManager`'s own path can launch the selected assistant as configured. */
    fun platformPathUsable(context: Context): Boolean {
        val component = ComponentName.unflattenFromString(currentAssistantSetting(context).orEmpty())
            ?: return false
        // AssistManager renders the assist intent with the assistant component, so that component
        // must be an activity, or the active voice service (the branch that shows a session).
        if (resolveActivity(context, component) != null) return true
        return component == activeVoiceService()
    }

    /**
     * Starts the selected assistant directly, bypassing `AssistManager`. Used by
     * [PowerButtonCtsHooker] when the platform path would take its broken branch — for example
     * before this hooker's alignment has been applied, or on a build where the setting cannot be
     * written.
     */
    fun launchSelectedAssistant(context: Context, eventTime: Long, invocationType: Int): Boolean {
        val target = resolveTarget(context) ?: return false
        // A voice-interaction service must be shown through VIMS/AssistManager. Starting the
        // package's ACTION_ASSIST activity here is the exact failure this hook repairs: on GSA it
        // resolves to GoogleAppImplicitActionAssistGatewayInternal, which opens Google instead of
        // engaging Gemini. If the service path is temporarily unavailable, fail closed and let
        // the caller preserve the platform action rather than silently launch the wrong surface.
        if (target.voiceService != null && isVoiceServiceUsable(context, target.voiceService)) {
            DebugLog.w(
                SCOPE,
                "selected assistant has a usable voice service but the platform session " +
                    "path is unavailable; refusing ACTION_ASSIST activity fallback"
            )
            return false
        }
        val activity = target.activity ?: return false
        val intent = Intent(Intent.ACTION_ASSIST)
            .setComponent(activity)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("android.intent.extra.TIME", eventTime)
            .putExtra("invocation_type", invocationType)
            .putExtra("invocation_time_ms", android.os.SystemClock.elapsedRealtime())
            .putExtra("android.intent.extra.ASSIST_DISPLAY_ID", 0)
        // Hidden API: the module compiles against the public stub, so this is reflective.
        val started = runCatching {
            val method: Method = HostAccess.requirePublicMethod(Context::class.java,
                "startActivityAsUser",
                Intent::class.java,
                Class.forName("android.os.UserHandle"), accessible = false)
            method.invoke(context, intent, Process.myUserHandle())
            true
        }.getOrElse {
            runCatching {
                context.startActivity(intent)
                true
            }.getOrElse { t ->
                DebugLog.w(SCOPE, "could not launch the selected assistant", t)
                false
            }
        }
        if (started) DebugLog.i(SCOPE, "launched the selected assistant activity $activity")
        return started
    }

    // ─── Resolution ───────────────────────────────────────────────────────────

    /** The assistant the user chose: the ASSISTANT role holder, else whatever the setting names. */
    private fun assistantPackage(context: Context): String? {
        roleAssistantHolder(context)?.let { if (it.isNotEmpty()) return it }
        return ComponentName.unflattenFromString(currentAssistantSetting(context).orEmpty())?.packageName
    }

    /** Resolves the selected assistant's launchable activity and voice-interaction service. */
    private fun resolveTarget(context: Context): Target? {
        val packageName = assistantPackage(context) ?: return null
        return Target(
            packageName = packageName,
            activity = resolveAssistActivity(context, packageName),
            voiceService = resolveVoiceInteractionService(context, packageName)
        )
    }

    private fun resolveAssistActivity(context: Context, packageName: String): ComponentName? =
        runCatching {
            context.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_ASSIST).setPackage(packageName),
                PackageManager.MATCH_DEFAULT_ONLY
            )
        }.getOrDefault(emptyList())
            .firstNotNullOfOrNull { it.activityInfo?.let { info -> ComponentName(info.packageName, info.name) } }

    private fun resolveVoiceInteractionService(context: Context, packageName: String): ComponentName? =
        runCatching {
            context.packageManager.queryIntentServices(
                Intent(ACTION_VOICE_INTERACTION_SERVICE).setPackage(packageName),
                0
            )
        }.getOrDefault(emptyList())
            .firstNotNullOfOrNull { it.serviceInfo?.let { info -> ComponentName(info.packageName, info.name) } }

    private fun resolveActivity(context: Context, component: ComponentName): ComponentName? =
        runCatching {
            context.packageManager.getActivityInfo(component, 0)
            component
        }.getOrNull()

    /** `RoleManager.getRoleHoldersAsUser` is @hide, so this is reflective. */
    private fun roleAssistantHolder(context: Context): String? = runCatching {
        val roleManager = context.getSystemService("role") ?: return null
        val holders = roleManager.javaClass
            .cachedPublicMethod("getRoleHoldersAsUser", String::class.java, Class.forName("android.os.UserHandle"), accessible = false)
            .invoke(roleManager, ROLE_ASSISTANT, Process.myUserHandle()) as? List<*>
        holders?.firstOrNull() as? String
    }.onFailure {
        DebugLog.w(SCOPE, "could not read the ASSISTANT role holder", it)
    }.getOrNull()

    /** The active voice-interaction service, via the hidden AIDL. */
    private fun activeVoiceService(): ComponentName? = runCatching {
        val serviceManager = Class.forName("android.os.ServiceManager")
        val binder = HostAccess.requirePublicMethod(serviceManager, "getService", String::class.java, accessible = false)
            .invoke(null, SERVICE_VOICE_INTERACTION) as? android.os.IBinder ?: return null
        val stub = Class.forName("com.android.internal.app.IVoiceInteractionManagerService\$Stub")
        val service = HostAccess.requirePublicMethod(stub, "asInterface", android.os.IBinder::class.java, accessible = false)
            .invoke(null, binder) ?: return null
        // Resolve the method from the generated AIDL interface, not from the runtime Binder proxy.
        // On this ROM the proxy is a hidden framework implementation and reflective lookup on its
        // concrete class can fail even though the interface exposes the method.
        val interfaceClass = Class.forName("com.android.internal.app.IVoiceInteractionManagerService")
        HostAccess.requirePublicMethod(interfaceClass, "getActiveServiceComponentName", accessible = false).invoke(service) as? ComponentName
    }.onFailure {
        DebugLog.w(SCOPE, "could not read the active voice-interaction service", it)
    }.getOrNull()

    // ─── Alignment ────────────────────────────────────────────────────────────

    /**
     * Writes AOSP's alignment for the selected assistant, saving the previous values first so
     * [restore] can undo it.
     *
     * Preference order mirrors `VoiceInteractionManagerService$RoleObserver`: a usable
     * voice-interaction service wins, and the activity form is the fallback.
     */
    private fun align(context: Context) {
        val target = resolveTarget(context) ?: run {
            DebugLog.w(SCOPE, "no assistant is selected; leaving the settings alone")
            return
        }
        val voiceService = target.voiceService
        if (voiceService != null && isVoiceServiceUsable(context, voiceService)) {
            val desired = voiceService.flattenToShortString()
            rememberBackupIfNeeded(context)
            check(Settings.Secure.putString(context.contentResolver, SETTING_ASSISTANT, desired)) { "assistant alignment write rejected" }
            check(Settings.Secure.putString(context.contentResolver, SETTING_VOICE_SERVICE, desired)) { "voice-service alignment write rejected" }
            DebugLog.i(SCOPE, "aligned assistant + voice service to $desired")
            return
        }
        val activity = target.activity ?: run {
            // Nothing launchable and no usable service: leave the settings untouched rather than
            // make them worse.
            DebugLog.w(
                SCOPE,
                "${target.packageName} has no ACTION_ASSIST activity and no usable " +
                    "voice-interaction service; settings left untouched"
            )
            return
        }
        val desired = activity.flattenToShortString()
        rememberBackupIfNeeded(context)
        // Activity form: `assistant` names it and the active voice service is left as it is, so a
        // device-wide voice service (XiaoAI here) keeps its role. AssistManager's else-branch then
        // renders the assist intent against this activity.
        check(Settings.Secure.putString(context.contentResolver, SETTING_ASSISTANT, desired)) { "assistant alignment write rejected" }
        DebugLog.i(SCOPE, "aligned assistant to activity $desired (no usable voice service)")
    }

    /**
     * AOSP's own usability test, via `VoiceInteractionServiceInfo`: the voice-interaction metadata
     * must parse, declare `supportsAssist`, and name a recognition service. The recognition part is
     * not cosmetic — AOSP refuses the service without it and warns about boot loops on older
     * platforms.
     *
     * The `ServiceInfo` **must** be loaded with [VOICE_SERVICE_INFO_FLAGS]. Without `GET_META_DATA`
     * the framework's `loadXmlMetaData` returns null and the check fails with "No
     * android.voice_interaction meta-data for <pkg>" on a perfectly valid service — observed on
     * device, and the reason the service form was never selected.
     */
    private fun isVoiceServiceUsable(context: Context, component: ComponentName): Boolean =
        runCatching {
            val serviceInfo = context.packageManager.getServiceInfo(component, VOICE_SERVICE_INFO_FLAGS)
            val infoClass = Class.forName("android.service.voice.VoiceInteractionServiceInfo")
            val info = infoClass
                .getConstructor(PackageManager::class.java, android.content.pm.ServiceInfo::class.java)
                .newInstance(context.packageManager, serviceInfo)
            val parseError = HostAccess.requirePublicMethod(infoClass, "getParseError", accessible = false).invoke(info) as? String
            val supportsAssist = HostAccess.requirePublicMethod(infoClass, "getSupportsAssist", accessible = false).invoke(info) as? Boolean
            val recognition = HostAccess.requirePublicMethod(infoClass, "getRecognitionService", accessible = false).invoke(info)
            if (parseError != null) {
                DebugLog.w(SCOPE, "$component voice-interaction metadata: $parseError")
                return@runCatching false
            }
            val usable = supportsAssist == true && recognition != null
            DebugLog.i(
                SCOPE,
                "$component voice-interaction usable=$usable " +
                    "(supportsAssist=$supportsAssist recognition=${recognition != null})"
            )
            usable
        }.onFailure {
            DebugLog.w(SCOPE, "could not inspect the voice-interaction service $component", it)
        }.getOrDefault(false)

    /**
     * Puts the assistant settings back the way this hooker found them.
     *
     * Fail-safe: with no recorded original it changes nothing. The voice service is only put back
     * when it was actually recorded, so a value the device owns is never overwritten with a guess.
     */
    private fun restore() {
        val context = systemContext() ?: return
        val previousAssistant = SecureSettingStore.read(context, BACKUP_ASSISTANT)
        val previousService = SecureSettingStore.read(context, BACKUP_VOICE)
        if (!SecureSettingStore.has(context, BACKUP_ASSISTANT) &&
            !SecureSettingStore.has(context, BACKUP_VOICE)
        ) return
        val restoredAssistant =
            SecureSettingStore.restore(context, BACKUP_ASSISTANT, SETTING_ASSISTANT)
        val restoredService =
            SecureSettingStore.restore(context, BACKUP_VOICE, SETTING_VOICE_SERVICE)
        check(restoredAssistant && restoredService) { "assistant restore incomplete; originals retained for retry" }
        DebugLog.i(
            SCOPE,
            "restored assistant='$previousAssistant' (applied=$restoredAssistant) " +
                "voiceService='$previousService' (applied=$restoredService)"
        )
    }

    /** Records both originals once, before either write. */
    private fun rememberBackupIfNeeded(context: Context) {
        val assistant = Settings.Secure.getString(context.contentResolver, SETTING_ASSISTANT)
        val voice = Settings.Secure.getString(context.contentResolver, SETTING_VOICE_SERVICE)
        check(SecureSettingStore.recordIfAbsent(context, BACKUP_ASSISTANT, assistant)) { "assistant backup not persisted" }
        check(SecureSettingStore.recordIfAbsent(context, BACKUP_VOICE, voice)) { "voice-service backup not persisted" }
    }

    /**
     * AOSP rewrites `assistant` whenever the ASSISTANT role changes, so re-apply when the value
     * this hooker depends on moves.
     */
    private fun initializeSettings(logFailure: Boolean): Boolean {
        if (!SystemServiceReadiness.contentReady()) return false
        if (isDefaultAssistantAction() && !SystemServiceReadiness.available("role")) return false
        // Bind observers before changing live settings; never report readiness for half an operation.
        if (!installSettingObserver(logFailure)) return false
        return applyAlignmentInternal(logFailure)
    }

    private fun installSettingObserver(logFailure: Boolean): Boolean {
        if (settingObserver?.isClosed == false) return true
        if (generationRetired || !SystemServiceReadiness.contentReady()) return false
        val context = systemContext() ?: return false
        val observer = object : android.database.ContentObserver(
            android.os.Handler(android.os.Looper.getMainLooper())
        ) {
            override fun onChange(selfChange: Boolean) {
                applyAlignment()
            }
        }
        return runCatching {
            val registration = generationRegistration({
                try {
                    context.contentResolver.registerContentObserver(
                        Settings.Secure.getUriFor(SETTING_ASSISTANT),
                        false,
                        observer
                    )
                    context.contentResolver.registerContentObserver(
                        Settings.Secure.getUriFor(SETTING_VOICE_SERVICE),
                        false,
                        observer
                    )
                } catch (t: Throwable) {
                    // One observer serves both URIs; unregistering it drops a partial registration.
                    ignoreFailure { context.contentResolver.unregisterContentObserver(observer) }
                    throw t
                }
            }) { context.contentResolver.unregisterContentObserver(observer) }
            settingObserver = registration
            if (registration.isClosed) return@runCatching false
            DebugLog.i(SCOPE, "secure setting observers ready")
            true
        }.onFailure {
            ignoreFailure { context.contentResolver.unregisterContentObserver(observer) }
            if (logFailure || SystemServiceReadiness.contentReady()) {
                DebugLog.w(SCOPE, "could not observe the assistant setting", it)
            } else {
                DebugLog.d(SCOPE, "assistant setting observer still waiting for system services")
            }
        }.getOrDefault(false)
    }

    // ─── Platform access ──────────────────────────────────────────────────────

    private val bottomCorners by hookSetting(0) { Preferences.getInt(PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS, 0) }
    private val bottomCornerLeft by hookSetting("") { Preferences.getString(PlatformSettingsKeys.KEY_BOTTOM_CORNER_LEFT_ACTION, "") }
    private val bottomCornerRight by hookSetting("") { Preferences.getString(PlatformSettingsKeys.KEY_BOTTOM_CORNER_RIGHT_ACTION, "") }

    private fun isDefaultAssistantAction(): Boolean =
        settingPowerButtonAction == PlatformSettingsKeys.POWER_BUTTON_ACTION_DEFAULT_ASSISTANT ||
            BottomCornerActions.uses(bottomCorners, bottomCornerLeft, bottomCornerRight, BottomCornerAction.DefaultAssistant)

    /** True while SystemUI holds a bounded lease for a temporary specific-assistant voice session. */
    private fun isTempAssistantLeaseActive(context: Context): Boolean {
        val raw = runCatching {
            Settings.Secure.getString(context.contentResolver, BottomCornerActions.TEMP_ASSISTANT_LEASE_KEY)
        }.getOrNull() ?: return false
        val until = raw.toLongOrNull() ?: return false
        if (until <= 0L) return false
        val now = android.os.SystemClock.elapsedRealtime()
        return now < until && (until - now) <= BottomCornerActions.MAX_TEMP_ASSISTANT_LEASE_MS
    }

    private fun currentAssistantSetting(context: Context): String? =
        runCatching { Settings.Secure.getString(context.contentResolver, SETTING_ASSISTANT) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }

    /**
     * system_server's own context. This hooker runs in system_server, which has no Application, so
     * `ActivityThread.currentApplication()` is null here; `getSystemContext()` is the usable one.
     */
    private fun systemContext(): Context? = runCatching {
        val activityThread = Class.forName("android.app.ActivityThread")
        val thread = HostAccess.requirePublicMethod(activityThread, "currentActivityThread", accessible = false).invoke(null) ?: return null
        HostAccess.requirePublicMethod(activityThread, "getSystemContext", accessible = false).invoke(thread) as? Context
    }.onFailure {
        DebugLog.w(SCOPE, "could not resolve the system context", it)
    }.getOrNull()
}
