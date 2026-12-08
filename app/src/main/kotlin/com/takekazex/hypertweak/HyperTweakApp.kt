package com.takekazex.hypertweak

import com.takekazex.hypertweak.settings.contract.AppSettingsKeys
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import android.app.Application
import android.content.Context
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.XposedServiceManager
import com.takekazex.hypertweak.hook.bootstrap.ProcessLogging
import com.takekazex.hypertweak.util.logging.DebugLog

class HyperTweakApp : Application() {
    override fun onCreate() {
        super.onCreate()

        ProcessLogging.bind(app = true)
        DebugLog.setProcessTag("app")
        com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsSignal.attach(this)
        com.takekazex.hypertweak.hook.nativebridge.NativeUpgradeManager.restore(this)
        // Synchronously initialize local preferences
        val localPrefs = getSharedPreferences(AppSettingsKeys.NAME, Context.MODE_PRIVATE)
        Preferences.init(localPrefs, useLocalOnly = true)
        Preferences.initLocalCache(this)
        // Binding can recover app-local settings from older versions.
        XposedServiceManager.init()
        com.takekazex.hypertweak.app.PreferencesAppSettings.bind(this)
        DebugLog.ensureSession()

        // The boot receiver normally re-applies this after OTA; opening the app is a second
        // recovery point if the OEM blocked the boot broadcast.
        val systemHelperManaged = runCatching {
            Preferences.getBoolean(PlatformSettingsKeys.KEY_SYSTEM_HELPER_MANAGED, false)
        }.getOrDefault(false)
        if (systemHelperManaged) {
            Thread({
                com.takekazex.hypertweak.app.DefaultAppServices.systemHelper.reconcileBlocking(this)
            }, "HyperTweak-SystemHelper").start()
        }
        // Boot/update receivers stay enabled only for features that recover state there.
        Thread({
            com.takekazex.hypertweak.app.SystemHelperStateReceiver.syncWakeReceiver(this)
            com.takekazex.hypertweak.util.platform.AdbTcpPort.syncWakeReceiver(this)
            // getExternalMediaDirs() is a StorageManager IPC; keep it off the main thread.
            runCatching { deleteRetiredNativeRuleFile() }.onFailure { DebugLog.w("App", "retired native rule cleanup failed", it) }
            // Packed share bundles are large; drop any the last share left behind.
            ApkShareProvider.pruneBundles(this)
        }, "HyperTweak-WakeReceivers").start()
    }

    /** Older builds wrote a native rule file into the app's media directory; nothing reads it now. */
    @Suppress("DEPRECATION")
    private fun deleteRetiredNativeRuleFile() {
        getExternalMediaDirs().orEmpty().filterNotNull().forEach { java.io.File(it, "hypertweak_native.conf").delete() }
    }
}
