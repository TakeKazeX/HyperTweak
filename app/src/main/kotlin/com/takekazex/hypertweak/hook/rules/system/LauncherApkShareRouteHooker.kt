package com.takekazex.hypertweak.hook.rules.system

import com.takekazex.hypertweak.hook.base.InstallPolicy
import android.content.Intent
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import com.takekazex.hypertweak.util.share.LauncherApkShare
import java.lang.reflect.Modifier

/**
 * Gives the launcher's restored "Share app" shortcut a destination.
 *
 * The Flutter launcher builds an implicit SEND with the APK MIME and the package name but no stream,
 * so nothing can receive the APK. `ActivityTaskManagerServiceImpl.hookStartActivity(Intent, String)`
 * runs inside `ActivityStarter.Request.resolveActivity` before resolution, and its result replaces the
 * request intent. Only that exact launcher request is re-targeted to the module's share page; the
 * caller identity and every other start keep their native path.
 */
object LauncherApkShareRouteHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = enabled

    private const val TAG = "LauncherApkShareRoute"
    private const val STUB = "com.android.server.wm.ActivityTaskManagerServiceStub"
    private const val IMPL = "com.android.server.wm.ActivityTaskManagerServiceImpl"
    private const val REQUEST = "com.android.server.wm.ActivityStarter\$Request"
    private const val SUPERVISOR = "com.android.server.wm.ActivityTaskSupervisor"

    private val enabled by hookSetting(false) {
        Preferences.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU, false)
    }

    override fun onHook() {
        val stub = STUB.toClassOrNull()
        val impl = IMPL.toClassOrNull()
        val method = if (stub == null || impl == null || !stub.isAssignableFrom(impl)) null
        else impl.declaredMethods.singleOrNull {
            it.name == "hookStartActivity" && !Modifier.isStatic(it.modifiers) &&
                it.returnType == Intent::class.java &&
                it.parameterTypes.contentEquals(arrayOf(Intent::class.java, String::class.java))
        }
        // The 31-unit wrapper is small enough to be inlined into its single caller; deoptimize
        // that caller, not the hot target itself.
        val caller = REQUEST.toClassOrNull()?.declaredMethods?.singleOrNull {
            it.name == "resolveActivity" && it.returnType == Int::class.javaPrimitiveType &&
                it.parameterTypes.singleOrNull()?.name == SUPERVISOR
        }
        if (method == null || caller == null) {
            DebugLog.hookSkipped(TAG, "launcher APK share route", "missing or ambiguous hookStartActivity contract")
            return
        }
        if (!deoptimize(caller)) {
            DebugLog.hookSkipped(TAG, "launcher APK share route", "cannot deoptimize the start resolver")
            return
        }
        method.hook {
            after { param ->
                if (!enabled) return@after
                HookFailurePolicy.open(TAG, "launcher APK share route", Unit) {
                    val intent = param.result as? Intent ?: return@open
                    val target = LauncherApkShare.requestedPackage(
                        callingPackage = param.args[1] as? String,
                        action = intent.action, type = intent.type,
                        explicit = intent.component != null || intent.`package` != null,
                        hasData = intent.data != null,
                        hasStream = intent.hasExtra(LauncherApkShare.EXTRA_STREAM),
                        packageExtra = intent.getStringExtra(LauncherApkShare.EXTRA_PACKAGE_NAME),
                        miSharePackageExtra = intent.getStringExtra(LauncherApkShare.EXTRA_MISHARE_PACKAGE_NAME),
                    ) ?: return@open
                    param.result = Intent()
                        .setClassName(LauncherApkShare.MODULE_PACKAGE, LauncherApkShare.ACTIVITY)
                        .putExtra(LauncherApkShare.EXTRA_PACKAGE_NAME, target)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                    DebugLog.i(TAG, "launcher share for $target routed to the module share page")
                }
            }
        }
        DebugLog.hookRegistered(TAG, "launcher APK share route")
    }
}
