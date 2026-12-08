package com.takekazex.hypertweak.hook.rules.systemui

import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.Context
import android.os.Binder
import android.os.Bundle
import android.os.Parcel
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.HostContext
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.BottomCornerAction
import com.takekazex.hypertweak.settings.contract.BottomCornerActions
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog

/** Consumes side markers only inside the verified Launcher startAssistant Binder route. */
internal class BottomCornerActionHooker(
    private val launchLens: (Context) -> Boolean,
    private val requestContextualSearch: () -> Boolean,
) : StaticHooker() {
    private companion object {
        private const val TAG = "BottomCornerAction"
        private const val LAUNCHER = "com.miui.home"
        private const val LEFT_MARKER = 0x485401
        private const val RIGHT_MARKER = 0x485402
        private const val STOCK_TRIGGER = 83
        private const val GESTURE_INVOCATION = 1
    }

    private val launcherRequest = ThreadLocal<Boolean>()
    private val corners by hookSetting(0) { Preferences.getInt(PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS, 0) }
    private val leftActionSpec by hookSetting("") { Preferences.getString(PlatformSettingsKeys.KEY_BOTTOM_CORNER_LEFT_ACTION, "") }
    private val rightActionSpec by hookSetting("") { Preferences.getString(PlatformSettingsKeys.KEY_BOTTOM_CORNER_RIGHT_ACTION, "") }
    private val assistantLauncher = BottomCornerAssistantLauncher()

    override fun onPrepareHotReload() {
        assistantLauncher.retire()
    }

    override fun onHook() {
        val launcherBinder = classLoader.loadClass("com.android.systemui.LauncherProxyService\$1")
        val post = HostAccess.requireDeclaredMethod(
            launcherBinder, "verifyCallerAndClearCallingIdentityPostMain",
            Runnable::class.java, String::class.java, accessible = true
        )
        val assistManagerClass = classLoader.loadClass("com.android.systemui.assist.AssistManager")
        val start = HostAccess.requireDeclaredMethod(
            assistManagerClass, "startAssist",
            Context::class.java, Bundle::class.java, accessible = true
        )
        // The proxy's onTransact can inline the short helper while dispatching Binder calls.
        deoptimize(HostAccess.requireDeclaredMethod(
            launcherBinder, "onTransact", Int::class.javaPrimitiveType!!,
            Parcel::class.java, Parcel::class.java, Int::class.javaPrimitiveType!!, accessible = true
        ))
        deoptimize(post)
        deoptimize(start)
        hookVoiceSessionHidden(assistManagerClass)
        start.hook("bottom_corner_start_assist") {
            before { param ->
                if (launcherRequest.get() != true) return@before
                val extras = param.args.getOrNull(1) as? Bundle ?: return@before
                if (extras.getInt("invocation_type") != GESTURE_INVOCATION) return@before
                val right = when (extras.getInt("triggered_by")) {
                    LEFT_MARKER -> false
                    RIGHT_MARKER -> true
                    else -> return@before
                }
                // Replace internal transport metadata before passing the request to any host path.
                val cleanExtras = Bundle(extras).apply { putInt("triggered_by", STOCK_TRIGGER) }
                param.args[1] = cleanExtras
                val action = BottomCornerActions.resolve(corners, leftActionSpec, rightActionSpec, right)
                if (action == BottomCornerAction.FollowSystem) return@before
                val context = param.args.getOrNull(0) as? Context ?: return@before
                if (action == BottomCornerAction.DefaultAssistant) {
                    DebugLog.i(TAG, "dispatch side=${if (right) "right" else "left"} action=default_assistant")
                    return@before
                }
                // Consume the marked request even if an optional provider is unavailable.
                param.result = null
                if (action == BottomCornerAction.Off) return@before
                val launched = runCatching {
                    val activity = context.getSystemService(ActivityManager::class.java)
                    val keyguard = context.getSystemService(KeyguardManager::class.java)
                    if (activity?.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE ||
                        keyguard?.isKeyguardLocked != false) return@runCatching false
                    when (action) {
                        BottomCornerAction.GoogleLens -> launchLens(context)
                        BottomCornerAction.CircleToSearch -> requestContextualSearch()
                        BottomCornerAction.Flashlight -> BottomCornerSystemActions.toggleFlashlight(context)
                        BottomCornerAction.ForceStop -> BottomCornerSystemActions.forceStopCurrentApp(context)
                        BottomCornerAction.Screenshot -> BottomCornerSystemActions.takeScreenshot(context)
                        BottomCornerAction.PreviousApp -> BottomCornerSystemActions.switchToPreviousApp(context)
                        BottomCornerAction.LockScreen -> BottomCornerSystemActions.lockScreen(context)
                        BottomCornerAction.ExpandNotifications -> BottomCornerSystemActions.expandNotifications(context)
                        BottomCornerAction.ExpandControlCenter -> BottomCornerSystemActions.expandControlCenter(context)
                        is BottomCornerAction.Assistant -> assistantLauncher.launch(context, action.packageName, cleanExtras)
                        BottomCornerAction.FollowSystem,
                        BottomCornerAction.Off,
                        BottomCornerAction.DefaultAssistant -> false
                    }
                }.onFailure { DebugLog.w(TAG, "bottom corner action failed", it) }.getOrDefault(false)
                DebugLog.i(TAG, "dispatch side=${if (right) "right" else "left"} action=${action.spec} requested=$launched")
            }
        }
        post.hook("bottom_corner_launcher_request") {
            before { param ->
                if (param.args.getOrNull(1) != "startAssistant") return@before
                val task = param.args.getOrNull(0) as? Runnable ?: return@before
                val context = HostContext.appContextOrNull ?: return@before
                if (context.packageManager.getPackagesForUid(Binder.getCallingUid())?.contains(LAUNCHER) != true) return@before
                param.args[0] = Runnable {
                    launcherRequest.set(true)
                    try {
                        task.run()
                    } finally {
                        launcherRequest.remove()
                    }
                }
            }
        }
    }

    /**
     * Structurally locates AssistManager's own IVoiceInteractionSessionListener$Stub inner class
     * so we observe session dismissal without registering a leaked Binder stub in system_server.
     */
    private fun hookVoiceSessionHidden(assistManagerClass: Class<*>) {
        val listenerStub = runCatching {
            Class.forName("com.android.internal.app.IVoiceInteractionSessionListener\$Stub", false, classLoader)
        }.getOrNull() ?: return
        val candidates = (1..12).mapNotNull { index ->
            runCatching {
                val cls = classLoader.loadClass("${assistManagerClass.name}\$$index")
                if (listenerStub.isAssignableFrom(cls)) cls else null
            }.getOrNull()
        }
        val targetClass = candidates.singleOrNull() ?: run {
            DebugLog.w(TAG, "expected 1 AssistManager voice listener inner class, found ${candidates.size}")
            return
        }
        val onHidden = runCatching {
            HostAccess.requireDeclaredMethod(targetClass, "onVoiceSessionHidden", accessible = true)
        }.getOrNull() ?: return
        onHidden.hook("bottom_corner_voice_session_hidden") {
            after { assistantLauncher.onVoiceSessionHidden() }
        }
    }
}
