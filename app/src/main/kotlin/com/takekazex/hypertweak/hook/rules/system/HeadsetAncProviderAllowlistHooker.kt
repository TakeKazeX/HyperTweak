package com.takekazex.hypertweak.hook.rules.system

import android.bluetooth.BluetoothDevice
import android.content.ContentProvider
import android.content.Context
import android.os.Bundle
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.base.InstallPolicy
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.util.logging.DebugLog
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/**
 * Allows platform-signed `com.android.systemui` to reach `MiuiBluetoothContentProvider`'s
 * `airpodsRepository` endpoint while `systemui_volume_headset_anc` is enabled, and tracks
 * explicit Off ("01") selections from our 4-mode bar so `SpatialAudioBlockerHooker` preserves
 * real Off across asynchronous Bluetooth storage callbacks.
 */
object HeadsetAncProviderAllowlistHooker : StaticHooker() {
    override val installPolicy = InstallPolicy.WHEN_ENABLED
    override fun isFeatureEnabled() = settingEnabled

    private val settingEnabled by hookSetting(false) {
        Preferences.getBoolean(SystemUiSettingsKeys.KEY_VOLUME_HEADSET_ANC, false)
    }

    private const val TAG = "HeadsetAnc"
    private const val PROVIDER = "com.android.bluetooth.ble.app.headset.miuibluetoothprovider.MiuiBluetoothContentProvider"
    private const val CHECKER = "com.android.bluetooth.ble.app.permission.PermissionChecker"
    private const val SYSTEM_UI = "com.android.systemui"
    private const val REPOSITORY = "airpodsRepository"
    private const val SEND_COMMAND = "send_command"
    private const val EXTRA_KEY = "extra_key"
    private const val EXTRA_VALUE = "extra_value"
    private const val EXTRA_DEVICE = "android.bluetooth.device.extra.DEVICE"
    private const val KEY_AIR_ANC = "air_anc"
    private const val AIR_ANC_OFF = "01"

    private val inSystemUiCall = ThreadLocal<Boolean>()
    private val explicitOffAddresses = ConcurrentHashMap.newKeySet<String>()

    /**
     * True while serving an explicit `airpodsRepository` call from our 4-mode SystemUI bar, or
     * when the target device was explicitly switched to Off ("01") from that bar.
     */
    fun shouldPreserveOff(vararg scopeRoots: Any?): Boolean {
        if (inSystemUiCall.get() == true) return true
        if (explicitOffAddresses.isEmpty()) return false
        return extractAddress(scopeRoots)?.let(explicitOffAddresses::contains) == true
    }

    private fun extractAddress(roots: Array<out Any?>): String? {
        for (root in roots) {
            when (root) {
                is BluetoothDevice -> return root.address
                is Bundle -> {
                    val device = root.getParcelable(EXTRA_DEVICE, BluetoothDevice::class.java)
                    if (device != null) return device.address
                }
                is Array<*> -> extractAddress(root)?.let { return it }
            }
        }
        return null
    }

    override fun onHook() {
        val providerClass = PROVIDER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, PROVIDER, "class not found")
            return
        }
        val checkerClass = CHECKER.toClassOrNull() ?: run {
            DebugLog.hookSkipped(TAG, CHECKER, "class not found")
            return
        }
        val callMethod = providerClass.declaredMethods.singleOrNull {
            it.name == "call" && !Modifier.isStatic(it.modifiers) &&
                it.returnType == Bundle::class.java &&
                it.parameterTypes.contentEquals(arrayOf(String::class.java, String::class.java, Bundle::class.java))
        }
        val stringArray = Array<String>::class.java
        val allowlistCheck = checkerClass.declaredMethods.singleOrNull {
            Modifier.isStatic(it.modifiers) && it.returnType == Boolean::class.javaPrimitiveType &&
                it.parameterTypes.contentEquals(arrayOf(Context::class.java, String::class.java, stringArray, stringArray))
        }
        val signatureCheck = checkerClass.declaredMethods.singleOrNull {
            Modifier.isStatic(it.modifiers) && it.returnType == Boolean::class.javaPrimitiveType &&
                it.parameterTypes.contentEquals(arrayOf(Context::class.java, String::class.java, stringArray))
        }
        if (callMethod == null || allowlistCheck == null || signatureCheck == null) {
            DebugLog.hookSkipped(
                TAG,
                "airpodsRepository allowlist contract",
                "call=${callMethod != null} allow=${allowlistCheck != null} sig=${signatureCheck != null}",
            )
            return
        }
        generationCleanup {
            inSystemUiCall.remove()
            explicitOffAddresses.clear()
        }
        callMethod.hook {
            before { param ->
                if (!settingEnabled) return@before
                if (param.args.getOrNull(0) != REPOSITORY) return@before
                val provider = param.thisObject as? ContentProvider ?: return@before
                val fromSystemUi = provider.callingPackage == SYSTEM_UI
                if (fromSystemUi) {
                    inSystemUiCall.set(true)
                }
                if (param.args.getOrNull(1) == SEND_COMMAND) {
                    val extras = param.args.getOrNull(2) as? Bundle
                    if (extras?.getString(EXTRA_KEY) == KEY_AIR_ANC) {
                        val address = extras.getParcelable(EXTRA_DEVICE, BluetoothDevice::class.java)?.address
                        val value = extras.getString(EXTRA_VALUE)
                        if (address != null) {
                            if (fromSystemUi && value == AIR_ANC_OFF) {
                                explicitOffAddresses.add(address)
                            } else {
                                explicitOffAddresses.remove(address)
                            }
                        }
                    }
                }
            }
            after {
                inSystemUiCall.remove()
            }
        }
        allowlistCheck.hook {
            before { param ->
                if (!settingEnabled || inSystemUiCall.get() != true) return@before
                if (param.args.getOrNull(1) != SYSTEM_UI) return@before
                val verified = runCatching {
                    signatureCheck.invoke(null, param.args[0], SYSTEM_UI, param.args[3]) == true
                }.onFailure { DebugLog.w(TAG, "SystemUI signature check failed", it) }.getOrDefault(false)
                if (verified) {
                    param.result = true
                }
            }
        }
        DebugLog.i(TAG, "hooked $PROVIDER + $CHECKER for SystemUI airpodsRepository")
    }
}
