package com.takekazex.hypertweak.hook.rules.systemui

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.util.logging.DebugLog

/** Executes SystemUI-hosted system actions invoked from a bottom corner gesture. */
internal object BottomCornerSystemActions {
    private const val TAG = "BottomCornerAction"
    private const val ACTION_TOGGLE_TORCH = "miui.intent.action.TOGGLE_TORCH"
    private const val EXTRA_IS_TOGGLE = "miui.intent.extra.IS_TOGGLE"
    private const val ACTION_CAPTURE_SCREENSHOT = "android.intent.action.CAPTURE_SCREENSHOT"

    private val PROTECTED_PACKAGES = setOf(
        "com.miui.home",
        "com.miui.fliphome",
        "com.android.systemui",
        "android",
    )

    fun toggleFlashlight(context: Context): Boolean {
        val intent = Intent(ACTION_TOGGLE_TORCH).putExtra(EXTRA_IS_TOGGLE, true)
        return sendCurrentUserBroadcast(context, intent)
    }

    fun takeScreenshot(context: Context): Boolean {
        val intent = Intent(ACTION_CAPTURE_SCREENSHOT)
        return sendCurrentUserBroadcast(context, intent)
    }

    fun lockScreen(context: Context): Boolean {
        val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
        return runCatching {
            HostAccess.requirePublicMethod(
                PowerManager::class.java,
                "goToSleep",
                Long::class.javaPrimitiveType!!,
                accessible = false,
            ).invoke(powerManager, SystemClock.uptimeMillis())
            true
        }.onFailure { DebugLog.w(TAG, "lockScreen failed", it) }.getOrDefault(false)
    }

    fun expandNotifications(context: Context): Boolean = invokeStatusBarPanel(context, "expandNotificationsPanel")

    fun expandControlCenter(context: Context): Boolean = invokeStatusBarPanel(context, "expandSettingsPanel")

    fun forceStopCurrentApp(context: Context): Boolean {
        val topTask = getRunningTasks(context, 5).firstOrNull() ?: return false
        val pkg = (topTask.topActivity ?: topTask.baseActivity)?.packageName ?: return false
        if (pkg in PROTECTED_PACKAGES || pkg == defaultHomePackage(context)) {
            DebugLog.d(TAG, "forceStopCurrentApp skipped protected package=$pkg")
            return false
        }
        val activityManager = context.getSystemService(ActivityManager::class.java) ?: return false
        return runCatching {
            HostAccess.requirePublicMethod(
                ActivityManager::class.java,
                "forceStopPackage",
                String::class.java,
                accessible = false,
            ).invoke(activityManager, pkg)
            DebugLog.i(TAG, "force-stopped foreground app=$pkg")
            true
        }.onFailure { DebugLog.w(TAG, "forceStopCurrentApp failed for $pkg", it) }.getOrDefault(false)
    }

    // Runs inside SystemUI, which holds START_TASKS_FROM_RECENTS / REORDER_TASKS.
    @SuppressLint("MissingPermission")
    fun switchToPreviousApp(context: Context): Boolean {
        val homePkg = defaultHomePackage(context)
        val topTask = getRunningTasks(context, 1).firstOrNull()
        val topPkg = (topTask?.topActivity ?: topTask?.baseActivity)?.packageName
        val topTaskId = topTask?.taskId ?: -1
        val onHome = topPkg == null || topPkg == homePkg || topPkg in PROTECTED_PACKAGES

        val recentTasks = getRecentTasks(context, 15)
        val target = recentTasks.firstOrNull { task ->
            val pkg = task.baseIntent.component?.packageName
                ?: task.origActivity?.packageName
                ?: task.topActivity?.packageName
                ?: return@firstOrNull false
            if (pkg in PROTECTED_PACKAGES || pkg == homePkg) return@firstOrNull false
            val targetId = task.taskId
            if (targetId < 0) return@firstOrNull false
            if (!onHome && targetId == topTaskId) return@firstOrNull false
            true
        } ?: return false

        val targetId = target.taskId
        val startedFromRecents = runCatching {
            val atm = activityTaskManagerService() ?: return@runCatching false
            val res = HostAccess.requirePublicMethod(
                atm.javaClass,
                "startActivityFromRecents",
                Int::class.javaPrimitiveType!!,
                Bundle::class.java,
                accessible = false,
            ).invoke(atm, targetId, null) as? Int ?: -1
            res >= 0
        }.onFailure { DebugLog.d(TAG, "startActivityFromRecents failed: ${it.message}") }.getOrDefault(false)
        if (startedFromRecents) return true

        val activityManager = context.getSystemService(ActivityManager::class.java) ?: return false
        return runCatching {
            activityManager.moveTaskToFront(targetId, 0)
            true
        }.onFailure { DebugLog.w(TAG, "moveTaskToFront failed for task=$targetId", it) }.getOrDefault(false)
    }

    private fun invokeStatusBarPanel(context: Context, methodName: String): Boolean {
        val statusBar = context.getSystemService("statusbar") ?: return false
        return runCatching {
            HostAccess.requirePublicMethod(statusBar.javaClass, methodName, accessible = false)
                .invoke(statusBar)
            true
        }.onFailure { DebugLog.w(TAG, "$methodName failed", it) }.getOrDefault(false)
    }

    private fun sendCurrentUserBroadcast(context: Context, intent: Intent): Boolean {
        return runCatching {
            val currentUser = HostAccess.requirePublicField(UserHandle::class.java, "CURRENT", accessible = false)
                .get(null) as UserHandle
            HostAccess.requirePublicMethod(
                Context::class.java,
                "sendBroadcastAsUser",
                Intent::class.java,
                UserHandle::class.java,
                accessible = false,
            ).invoke(context, intent, currentUser)
            true
        }.getOrElse {
            runCatching {
                context.sendBroadcast(intent)
                true
            }.onFailure { err -> DebugLog.w(TAG, "broadcast ${intent.action} failed", err) }.getOrDefault(false)
        }
    }

    private fun defaultHomePackage(context: Context): String? = runCatching {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
    }.getOrNull()

    private fun activityTaskManagerService(): Any? = runCatching {
        val atmClass = Class.forName("android.app.ActivityTaskManager")
        HostAccess.requirePublicMethod(atmClass, "getService", accessible = false).invoke(null)
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun getRunningTasks(context: Context, maxNum: Int): List<ActivityManager.RunningTaskInfo> {
        runCatching {
            val atm = activityTaskManagerService() ?: return@runCatching null
            val list = HostAccess.requirePublicMethod(
                atm.javaClass,
                "getTasks",
                Int::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!,
                Boolean::class.javaPrimitiveType!!,
                accessible = false,
            ).invoke(atm, maxNum, false, false) as? List<*>
            list?.filterIsInstance<ActivityManager.RunningTaskInfo>()
        }.getOrNull()?.let { if (it.isNotEmpty()) return it }

        val am = context.getSystemService(ActivityManager::class.java) ?: return emptyList()
        return runCatching { am.getRunningTasks(maxNum) ?: emptyList() }.getOrDefault(emptyList())
    }

    @Suppress("DEPRECATION")
    private fun getRecentTasks(context: Context, maxNum: Int): List<ActivityManager.RecentTaskInfo> {
        runCatching {
            val atm = activityTaskManagerService() ?: return@runCatching null
            val userId = HostAccess.requirePublicMethod(UserHandle::class.java, "getIdentifier", accessible = false)
                .invoke(Process.myUserHandle()) as? Int ?: 0
            val slice = HostAccess.requirePublicMethod(
                atm.javaClass,
                "getRecentTasks",
                Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!,
                accessible = false,
            ).invoke(atm, maxNum, 0, userId) ?: return@runCatching null
            val list = HostAccess.requirePublicMethod(slice.javaClass, "getList", accessible = false)
                .invoke(slice) as? List<*>
            list?.filterIsInstance<ActivityManager.RecentTaskInfo>()
        }.getOrNull()?.let { if (it.isNotEmpty()) return it }

        val am = context.getSystemService(ActivityManager::class.java) ?: return emptyList()
        return runCatching { am.getRecentTasks(maxNum, 0) ?: emptyList() }.getOrDefault(emptyList())
    }
}
