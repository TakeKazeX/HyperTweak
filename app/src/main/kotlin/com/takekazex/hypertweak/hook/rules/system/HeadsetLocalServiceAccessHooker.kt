package com.takekazex.hypertweak.hook.rules.system

import android.content.Context
import android.content.pm.PackageManager
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.HookFailurePolicy
import com.takekazex.hypertweak.hook.base.HostAccess
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Modifier

/**
 * Lets SystemUI bind MiLink's `com.miui.headset.runtime.HeadsetLocalService` (`:core`) while
 * `systemui_volume_headset_anc` is on.
 *
 * The service is guarded by `miui.permission.ACCESS_HEADSET_LOCAL` (signature|privileged), which
 * SystemUI does not request, so `ActiveServices.retrieveServiceLocked` rejects the bind through
 * the static `ActivityManagerService.checkComponentPermission(String,int,int,int,boolean)`. Only
 * that permission is granted, and only to the uid that owns `com.android.systemui`. MiLink's own
 * `RestrictAccessCheck` (same-signature or core uid) still runs on every call.
 */
object HeadsetLocalServiceAccessHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingEnabled

    private val settingEnabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_VOLUME_HEADSET_ANC, false)
    }

    override val hookerName = "HeadsetLocalServiceAccess"
    private const val TAG = "HeadsetAnc"
    private const val AMS = "com.android.server.am.ActivityManagerService"
    private const val PERMISSION = "miui.permission.ACCESS_HEADSET_LOCAL"
    private const val SYSTEM_UI = "com.android.systemui"

    override fun onHook() {
        val type = AMS.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, AMS, "class not found")
            return
        }
        val int = Int::class.javaPrimitiveType!!
        val check = type.declaredMethods.singleOrNull {
            it.name == "checkComponentPermission" && Modifier.isStatic(it.modifiers) && it.returnType == int &&
                it.parameterTypes.contentEquals(arrayOf(String::class.java, int, int, int, Boolean::class.javaPrimitiveType))
        } ?: run {
            DebugLog.hookSkipped(TAG, "$AMS#checkComponentPermission", "signature not found")
            return
        }
        check.hook {
            before { param ->
                if (!settingEnabled || param.args[0] != PERMISSION) return@before
                val uid = param.args[2] as Int
                val granted = HookFailurePolicy.open(TAG, "checkComponentPermission", false) { isSystemUi(uid) }
                if (granted) param.result = PackageManager.PERMISSION_GRANTED
            }
        }
        DebugLog.d(TAG, "hooked $AMS#checkComponentPermission for $PERMISSION")
    }

    private fun isSystemUi(uid: Int): Boolean {
        val packages = systemContext().packageManager.getPackagesForUid(uid) ?: return false
        return SYSTEM_UI in packages
    }

    /** system_server has no Application; `getSystemContext()` is its usable context. */
    private fun systemContext(): Context {
        val activityThread = Class.forName("android.app.ActivityThread")
        val thread = HostAccess.requirePublicMethod(activityThread, "currentActivityThread", accessible = false).invoke(null)
        return HostAccess.requirePublicMethod(activityThread, "getSystemContext", accessible = false).invoke(thread) as Context
    }
}
