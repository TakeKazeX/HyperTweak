package com.takekazex.hypertweak.hook.bootstrap

import org.junit.Assert.*
import org.junit.Test

class PackageHookPlanTest {
    private fun names(steps: List<HookStep>) = steps.map {
        when (it) {
            is HookStep.Install<*> -> it.target.simpleName
            HookStep.Icons -> "@icons"
        }
    }

    @Test fun coldStartSplitsPartitionHeavyHostsWithoutDroppingSteps() {
        for (pkg in listOf("com.android.systemui", "com.android.settings", "com.miui.securitycenter")) {
            val ctx = com.takekazex.hypertweak.hook.base.ModuleContext(
                processName = pkg,
                packageName = pkg,
                isSystemServer = false,
                isFirstPackage = true,
                appContext = null
            )
            val all = names(PackageHookPlan.steps(pkg, pkg))
            val (early, deferred) = requireNotNull(PackageHookPlan.coldStartSplit(ctx)) { "missing split for $pkg" }
            assertTrue("$pkg early should be non-empty", early.isNotEmpty())
            assertTrue("$pkg deferred should be non-empty", deferred.isNotEmpty())
            assertEquals("$pkg split count mismatch", all.size, early.size + deferred.size)
            assertEquals("$pkg split set mismatch", all.toSet(), (names(early) + names(deferred)).toSet())
        }
    }
}
