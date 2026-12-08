package com.takekazex.hypertweak.hook.base

import org.junit.Assert.*
import org.junit.Test

class HotReloadHostRecoveryTest {
    @Test fun `first upgrade recovers new hosts even without a previous feature payload`() {
        val events = mutableListOf<String>()
        HotReloadHostRecovery.run(listOf("existing", "new"), mapOf("existing" to 7), { it },
            { hook, state -> events += "restore:$hook:$state" },
            { events += "recover:$it" }, { _, error -> throw error })
        assertEquals(listOf("restore:existing:7", "recover:existing", "recover:new"), events)
    }

}
