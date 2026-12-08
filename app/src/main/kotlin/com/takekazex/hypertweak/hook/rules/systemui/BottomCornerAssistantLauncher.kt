package com.takekazex.hypertweak.hook.rules.systemui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HookExecutors
import com.takekazex.hypertweak.settings.contract.BottomCornerActions
import com.takekazex.hypertweak.util.logging.DebugLog
import java.util.concurrent.ExecutorService

/**
 * Launches a specific installed assistant with a full voice-interaction session, temporarily
 * switching the active voice-interaction service when needed and restoring the original system
 * settings once the session hides.
 */
internal class BottomCornerAssistantLauncher {
    private companion object {
        private const val TAG = "BottomCornerAssistant"
        private const val SETTING_ASSISTANT = "assistant"
        private const val SETTING_VOICE_SERVICE = "voice_interaction_service"
        private const val ACTION_VOICE_INTERACTION_SERVICE = "android.service.voice.VoiceInteractionService"
        private const val SHOW_SOURCE_ASSIST_GESTURE = 4
        private const val VOICE_SERVICE_INFO_FLAGS =
            PackageManager.GET_META_DATA or 0x00080000 or 0x00040000
        private const val POLL_INTERVAL_MS = 25L
        private const val POLL_TIMEOUT_MS = 2000L
        private const val RESTORE_DELAY_AFTER_HIDE_MS = 350L
        private const val LEASE_DURATION_MS = 120_000L
    }

    private data class SavedSettings(
        val assistant: String?,
        val voiceService: String?,
        val activeTarget: String,
        val context: Context,
    )

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var executor: ExecutorService? = null
    @Volatile private var retired = false
    private var saved: SavedSettings? = null
    private var requestSeq = 0L

    private val restoreRunnable = Runnable { restoreIfNeeded("session_hidden") }
    private val leaseExpiryRunnable = Runnable { restoreIfNeeded("lease_timeout") }

    fun launch(context: Context, packageName: String, extras: Bundle): Boolean {
        if (retired) return false
        val appContext = context.applicationContext ?: context
        val voiceService = resolveVoiceInteractionService(appContext, packageName)
        if (voiceService != null && isVoiceServiceUsable(appContext, voiceService)) {
            val worker = ensureExecutor() ?: return false
            val args = Bundle(extras).apply {
                if (!containsKey("android.intent.extra.ASSIST_DISPLAY_ID")) {
                    val displayId = runCatching { context.display.displayId }.getOrDefault(0)
                    putInt("android.intent.extra.ASSIST_DISPLAY_ID", displayId)
                }
                putLong("invocation_time_ms", SystemClock.elapsedRealtime())
            }
            val seq = synchronized(lock) {
                mainHandler.removeCallbacks(restoreRunnable)
                mainHandler.removeCallbacks(leaseExpiryRunnable)
                ++requestSeq
            }
            worker.execute {
                runVoiceSession(appContext, voiceService, args, seq)
            }
            return true
        }
        return launchAssistActivityFallback(appContext, packageName, extras)
    }

    fun onVoiceSessionHidden() {
        val hasSaved = synchronized(lock) { saved != null }
        if (!hasSaved) return
        mainHandler.removeCallbacks(restoreRunnable)
        mainHandler.postDelayed(restoreRunnable, RESTORE_DELAY_AFTER_HIDE_MS)
    }

    fun retire() {
        retired = true
        mainHandler.removeCallbacks(restoreRunnable)
        mainHandler.removeCallbacks(leaseExpiryRunnable)
        synchronized(lock) {
            executor?.shutdownNow()
            executor = null
        }
        restoreIfNeeded("retire")
    }

    private fun ensureExecutor(): ExecutorService? = synchronized(lock) {
        if (retired) return null
        executor?.takeIf { !it.isShutdown } ?: HookExecutors.serial("HyperTweak-CornerAssist").also { executor = it }
    }

    private fun runVoiceSession(
        context: Context,
        targetService: ComponentName,
        args: Bundle,
        seq: Long,
    ) {
        if (retired) return
        val assistUtils = createAssistUtils(context) ?: run {
            DebugLog.w(TAG, "AssistUtils unavailable for $targetService")
            return
        }
        val activeNow = getActiveService(assistUtils)
        if (activeNow == targetService) {
            val shown = showSessionForActiveService(assistUtils, args, context.attributionTag)
            DebugLog.i(TAG, "direct voice session target=$targetService shown=$shown")
            return
        }

        val targetStr = targetService.flattenToShortString()
        val cr = context.contentResolver
        synchronized(lock) {
            if (retired || seq != requestSeq) return
            val existing = saved
            saved = if (existing == null) {
                SavedSettings(
                    assistant = Settings.Secure.getString(cr, SETTING_ASSISTANT),
                    voiceService = Settings.Secure.getString(cr, SETTING_VOICE_SERVICE),
                    activeTarget = targetStr,
                    context = context,
                )
            } else {
                existing.copy(activeTarget = targetStr)
            }
        }

        val leaseUntil = SystemClock.elapsedRealtime() + LEASE_DURATION_MS
        runCatching {
            Settings.Secure.putString(cr, BottomCornerActions.TEMP_ASSISTANT_LEASE_KEY, leaseUntil.toString())
            Settings.Secure.putString(cr, SETTING_ASSISTANT, targetStr)
            Settings.Secure.putString(cr, SETTING_VOICE_SERVICE, targetStr)
        }.onFailure {
            DebugLog.w(TAG, "failed to switch voice service to $targetStr", it)
            restoreIfNeeded("write_failed")
            return
        }

        val deadline = SystemClock.elapsedRealtime() + POLL_TIMEOUT_MS
        var ready = false
        while (!retired && SystemClock.elapsedRealtime() < deadline) {
            if (synchronized(lock) { seq != requestSeq }) return
            if (getActiveService(assistUtils) == targetService) {
                ready = true
                break
            }
            try {
                Thread.sleep(POLL_INTERVAL_MS)
            } catch (_: InterruptedException) {
                return
            }
        }

        if (retired || synchronized(lock) { seq != requestSeq }) return

        if (!ready) {
            DebugLog.w(TAG, "timed out waiting for voice service $targetService to bind")
            restoreIfNeeded("bind_timeout")
            return
        }

        val shown = showSessionForActiveService(assistUtils, args, context.attributionTag)
        DebugLog.i(TAG, "temporary voice session target=$targetService shown=$shown")
        if (!shown) {
            restoreIfNeeded("show_failed")
            return
        }
        mainHandler.removeCallbacks(leaseExpiryRunnable)
        mainHandler.postDelayed(leaseExpiryRunnable, LEASE_DURATION_MS)
    }

    private fun restoreIfNeeded(reason: String) {
        val state = synchronized(lock) {
            val current = saved ?: return
            saved = null
            mainHandler.removeCallbacks(restoreRunnable)
            mainHandler.removeCallbacks(leaseExpiryRunnable)
            current
        }
        val cr = state.context.contentResolver
        runCatching {
            val currentVoice = Settings.Secure.getString(cr, SETTING_VOICE_SERVICE)
            if (currentVoice == state.activeTarget) {
                Settings.Secure.putString(cr, SETTING_ASSISTANT, state.assistant)
                Settings.Secure.putString(cr, SETTING_VOICE_SERVICE, state.voiceService)
            }
            Settings.Secure.putString(cr, BottomCornerActions.TEMP_ASSISTANT_LEASE_KEY, "0")
            DebugLog.i(TAG, "restored assistant settings after $reason (voice=${state.voiceService})")
        }.onFailure {
            DebugLog.w(TAG, "failed to restore assistant settings ($reason)", it)
        }
    }

    private fun launchAssistActivityFallback(context: Context, packageName: String, extras: Bundle): Boolean {
        val activity = runCatching {
            context.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_ASSIST).setPackage(packageName),
                PackageManager.MATCH_DEFAULT_ONLY,
            )
        }.getOrDefault(emptyList())
            .firstNotNullOfOrNull { it.activityInfo?.let { info -> ComponentName(info.packageName, info.name) } }
            ?: return false
        val intent = Intent(Intent.ACTION_ASSIST)
            .setComponent(activity)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtras(extras)
        return runCatching {
            context.startActivity(intent)
            DebugLog.i(TAG, "launched assist activity fallback=$activity")
            true
        }.onFailure { DebugLog.w(TAG, "assist activity fallback failed for $activity", it) }.getOrDefault(false)
    }

    private fun resolveVoiceInteractionService(context: Context, packageName: String): ComponentName? =
        runCatching {
            context.packageManager.queryIntentServices(
                Intent(ACTION_VOICE_INTERACTION_SERVICE).setPackage(packageName),
                0,
            )
        }.getOrDefault(emptyList())
            .firstNotNullOfOrNull { it.serviceInfo?.let { info -> ComponentName(info.packageName, info.name) } }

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
            parseError == null && supportsAssist == true && recognition != null
        }.getOrDefault(false)

    private fun createAssistUtils(context: Context): Any? = runCatching {
        val assistUtilsClass = Class.forName("com.android.internal.app.AssistUtils")
        assistUtilsClass.getConstructor(Context::class.java).newInstance(context)
    }.onFailure { DebugLog.w(TAG, "failed to construct AssistUtils", it) }.getOrNull()

    private fun getActiveService(assistUtils: Any): ComponentName? = runCatching {
        HostAccess.requirePublicMethod(assistUtils.javaClass, "getActiveServiceComponentName", accessible = false)
            .invoke(assistUtils) as? ComponentName
    }.getOrNull()

    private fun showSessionForActiveService(assistUtils: Any, args: Bundle, attributionTag: String?): Boolean =
        runCatching {
            val showCbClass = Class.forName("com.android.internal.app.IVoiceInteractionSessionShowCallback")
            val method = HostAccess.requirePublicMethod(
                assistUtils.javaClass,
                "showSessionForActiveService",
                Bundle::class.java,
                Int::class.javaPrimitiveType!!,
                String::class.java,
                showCbClass,
                IBinder::class.java,
                accessible = false,
            )
            method.invoke(assistUtils, args, SHOW_SOURCE_ASSIST_GESTURE, attributionTag, null, null) as? Boolean ?: false
        }.onFailure { DebugLog.w(TAG, "showSessionForActiveService failed", it) }.getOrDefault(false)
}
