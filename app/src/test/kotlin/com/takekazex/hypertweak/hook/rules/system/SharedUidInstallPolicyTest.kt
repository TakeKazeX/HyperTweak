package com.takekazex.hypertweak.hook.rules.system

import org.junit.Assert.*
import org.junit.Test

class SharedUidInstallPolicyTest {
    private val ordinary = SharedUidInstallPolicy.Target(10_123, false, false, false, false)
    private val plugin = SharedUidInstallPolicy.Target(1_000, true, true, false, true)

    @Test fun ordinarySharedUidKeepsItsOriginalBoundary() {
        for (systemEnabled in listOf(false, true)) {
            assertTrue(SharedUidInstallPolicy.allows(-8, systemEnabled, ordinary))
            assertFalse(SharedUidInstallPolicy.allows(-7, systemEnabled, ordinary))
            assertFalse(SharedUidInstallPolicy.allows(-8, systemEnabled, ordinary.copy(factoryPackage = true)))
        }
    }

    @Test fun systemPluginUpdateAndMembershipRequireTheExtraOption() {
        for (error in listOf(-7, -8)) {
            assertFalse(SharedUidInstallPolicy.allows(error, false, plugin))
            assertTrue(SharedUidInstallPolicy.allows(error, true, plugin))
        }
    }

}
