package com.takekazex.hypertweak.hook.bootstrap

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class PackageHookPlanTest {
    private fun names(steps: List<HookStep>) = steps.map {
        when (it) {
            is HookStep.Install<*> -> it.target.simpleName
            HookStep.Icons -> "@icons"
        }
    }

    @Test fun knownRoutesKeepTheirBaselineHooksInOrder() {
        val json = requireNotNull(javaClass.getResourceAsStream("/hook-package-plan-baseline.json"))
            .bufferedReader().use { it.readText() }
        val cases = JSONArray(json)
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            val pkg = case.getString("package")
            val process = case.getString("process")
            val targets = case.getJSONArray("targets")
            val expected = (0 until targets.length()).map { targets.getString(it) }
            val actual = names(PackageHookPlan.steps(pkg, process))
            val existing = if (expected.isEmpty()) actual else actual.filter { it in expected }
            assertEquals("$pkg/$process", expected, existing)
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
