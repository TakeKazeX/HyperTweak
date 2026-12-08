package com.takekazex.hypertweak.hook.runtime.settings

import com.takekazex.hypertweak.hook.bootstrap.RuntimeSettingsParticipants
import org.junit.Assert.*
import org.junit.Test

class SettingsParticipantRegistryTest {
    @Test fun everyRealProcessPlanCoversItsSchemaWithoutInitializingOrApplyingHooks() {
        val unexpected = { error("registration must not apply host effects") }
        val actions = RuntimeSettingsParticipants.Actions(
            icons = { unexpected() }, publishNative = { unexpected() }, aod = { unexpected() },
            header = { unexpected() }, notificationText = { unexpected() }, hookers = { unexpected() },
            retired = { unexpected() }
        )
        val processNames = RuntimeSettingsGroups.targets + setOf(
            "system_server", "com.miui.securitycenter.power", "com.android.contacts:business", "unscoped",
        )
        for (process in processNames) {
            val dispatcher = SettingsReloadDispatcher(
                post = { _, _ -> unexpected() }, remove = { unexpected() }, failure = { _, _ -> unexpected() }
            )
            RuntimeSettingsParticipants.install(dispatcher, process, process == "system_server", actions)
        }
    }
}
