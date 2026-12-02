package com.takekazex.hypertweak.hook.rules.settings

import android.app.Activity
import android.net.wifi.WifiConfiguration
import android.os.Bundle
import com.takekazex.hypertweak.hook.base.HostSelect
import com.takekazex.hypertweak.hook.base.StaticHooker
import com.takekazex.hypertweak.util.logging.DebugLog

/**
 * Settings' Wi-Fi share sheet receives a masked `preSharedKey` (`*`). This fix has no switch, so it
 * stays installed while the switch-gated [WifiDetailsHooker] features are off.
 */
object WifiPasswordShareHooker : StaticHooker() {
    override fun onHook() {
        // Intercept WifiShareFloatingActivity.onCreate to unmask preSharedKey (fixing asterisk *)
        val shareActivityClass = "com.android.settings.wifi.WifiShareFloatingActivity".toClassOrNull()
        if (shareActivityClass != null) {
            val onCreateMethod = HostSelect.method(shareActivityClass) { name("onCreate"); params(Bundle::class.java) }

            if (onCreateMethod != null) {
                deoptimize(onCreateMethod)
                onCreateMethod.hook("wifi_share_floating_activity_on_create") {
                    before { param ->
                        val activity = param.thisObject as? Activity ?: return@before
                        val intent = activity.intent ?: return@before
                        val wifiConfig = intent.getParcelableExtra("extra_wifi_config", WifiConfiguration::class.java)
                        if (wifiConfig != null) {
                            val unmasked = WifiDetailsHooker.getUnmaskedWifiConfiguration(activity, wifiConfig)
                            intent.putExtra("extra_wifi_config", unmasked)
                        }
                    }
                    after { param ->
                        val activity = param.thisObject as? Activity ?: return@after
                        val wifiConfigField = HostSelect.field(activity.javaClass, "wifi.share.config") {
                            name("mWifiConfig")
                            type(WifiConfiguration::class.java)
                        }
                        val current = wifiConfigField?.get(activity) as? WifiConfiguration
                        if (current != null && (current.preSharedKey == null || current.preSharedKey == "*")) {
                            val unmasked = WifiDetailsHooker.getUnmaskedWifiConfiguration(activity, current)
                            wifiConfigField.set(activity, unmasked)
                        }
                    }
                }
            } else {
                DebugLog.hookSkipped("WifiPasswordShare", "WifiShareFloatingActivity#onCreate", "method not found")
            }
        }
    }
}
