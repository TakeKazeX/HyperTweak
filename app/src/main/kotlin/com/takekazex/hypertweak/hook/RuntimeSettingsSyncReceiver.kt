package com.takekazex.hypertweak.hook

import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsProtocol
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsReceipts
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsSignal
import com.takekazex.hypertweak.hook.runtime.settings.SettingsTransport
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Only registered, framework-authenticated consumers may request their settings subset or report it applied. */
open class RuntimeSettingsSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != RuntimeSettingsProtocol.REQUEST && intent.action != RuntimeSettingsProtocol.APPLIED) return
        val sender = sentFromPackage ?: return
        if (sender !in com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups.targets ||
            !SettingsTransport.trusted(context, sender, sentFromUid, sender)) return
        if (intent.action == RuntimeSettingsProtocol.APPLIED) {
            RuntimeSettingsProtocol.decodeReceipt(intent)?.let(RuntimeSettingsReceipts::deliver)
        } else RuntimeSettingsSignal.publishCommitted(sender)
    }
}

/** Permission-protected manifest endpoint; also starts a cold module process. */
class SystemRuntimeSettingsSyncReceiver : RuntimeSettingsSyncReceiver()
