package com.takekazex.hypertweak.hook.bootstrap

import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups
import com.takekazex.hypertweak.settings.contract.PhraseSettingsKeys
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

    @Test fun copyDirectFloatingWindowsInstallInBothActionProcesses() {
        val pkg = "com.xiaomi.aicr"
        for (process in listOf("$pkg:cognitionService", "$pkg:actionprovider")) {
            assertTrue(names(PackageHookPlan.steps(pkg, process)).contains("AicrCopyDirectFreeformHooker"))
        }
        assertFalse(names(PackageHookPlan.steps(pkg, pkg)).contains("AicrCopyDirectFreeformHooker"))
    }

    @Test fun flipOuterScreenAppsRouteToFlipHomeAndSystemServer() {
        val keys = com.takekazex.hypertweak.settings.contract.FlipSettingsKeys
        val home = keys.PACKAGE
        assertEquals(listOf("FlipHomeAllAppsHooker"), names(PackageHookPlan.steps(home, home)))
        assertTrue(PackageHookPlan.steps(home, "$home:remote").isEmpty())
        assertTrue(SystemServerHookPlan.steps(false).map { it.target.simpleName }.contains("FlipInterceptHooker"))
        assertTrue(RuntimeSettingsGroups.owns(home, keys.KEY_OUTER_SCREEN_ALL_APPS))
        assertTrue(RuntimeSettingsGroups.owns("android", keys.KEY_OUTER_SCREEN_ALL_APPS))
        assertFalse(RuntimeSettingsGroups.owns("com.miui.home", keys.KEY_OUTER_SCREEN_ALL_APPS))
    }

    @Test fun milinkSendAppAndClipboardRouteToTheirProcesses() {
        val keys = com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
        val milink = "com.milink.service"
        val clipboard = "com.milink.crossdeviceservice"
        for (process in listOf(milink, "com.milink.service.persistent", clipboard)) {
            assertTrue(process, names(PackageHookPlan.steps(milink, process)).contains("MiLinkSubScreenAppsHooker"))
        }
        assertTrue(names(PackageHookPlan.steps(milink, clipboard)).contains("MiLinkClipboardRegionHooker"))
        assertFalse(names(PackageHookPlan.steps(milink, milink)).contains("MiLinkClipboardRegionHooker"))
        assertTrue(RuntimeSettingsGroups.owns(milink, keys.KEY_MILINK_UNLOCK_SEND_APP))
        assertTrue(RuntimeSettingsGroups.owns(milink, keys.KEY_MILINK_IGNORE_CLIPBOARD_REGION))
        assertEquals(RuntimeSettingsGroups.forTarget(milink), RuntimeSettingsGroups.forProcess(clipboard))

        val mirror = "com.xiaomi.mirror"
        assertEquals(listOf("MirrorAllAppsHooker"), names(PackageHookPlan.steps(mirror, mirror)))
        assertTrue(PackageHookPlan.steps(mirror, "$mirror:remote").isEmpty())
        assertTrue(RuntimeSettingsGroups.owns(mirror, keys.KEY_MILINK_UNLOCK_SEND_APP))
        assertFalse(RuntimeSettingsGroups.owns(mirror, keys.KEY_MILINK_IGNORE_CLIPBOARD_REGION))
    }

    @Test fun linkTurboAppsInstallInTheSettingsMainProcess() {
        val settings = "com.android.settings"
        assertTrue(names(PackageHookPlan.steps(settings, settings)).contains("LinkTurboAppsHooker"))
        assertFalse(names(PackageHookPlan.steps(settings, "$settings:remote")).contains("LinkTurboAppsHooker"))
        assertTrue(RuntimeSettingsGroups.owns(settings, com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys.KEY_LINK_TURBO_ALL_APPS))
    }

    @Test fun settingsPageHooksStayOutOfSideProcesses() {
        val settings = "com.android.settings"
        val pageOnly = listOf(
            "ExperimentalSettingsRefreshHooker", "SettingsHooker", "BluetoothPluginHooker", "AonGestureSettingsHooker",
            "ChannelKeyguardToggleHooker", "NotificationMoreSettingsHooker", "NotificationBadgeSettingsHooker",
            "GoogleServicesSettingsHooker", "WifiDetailsHooker"
        )
        val main = names(PackageHookPlan.steps(settings, settings))
        val remote = names(PackageHookPlan.steps(settings, "$settings:remote"))
        assertTrue(main.containsAll(pageOnly))
        assertTrue(remote.intersect(pageOnly.toSet()).isEmpty())
        // Static helpers, controllers and credential classes are reachable from :remote services.
        assertTrue(remote.containsAll(listOf("AODHooker", "PasskeyHooker", "SpatialAudioHooker", "VisualPerceptionSettingsHooker")))
    }

    @Test fun neverScreenTimeoutInstallsInTheSettingsMainProcess() {
        val settings = "com.android.settings"
        assertTrue(names(PackageHookPlan.steps(settings, settings)).contains("NeverScreenTimeoutHooker"))
        assertFalse(names(PackageHookPlan.steps(settings, "$settings:remote")).contains("NeverScreenTimeoutHooker"))
        assertTrue(RuntimeSettingsGroups.owns(settings, com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys.KEY_ALLOW_NEVER_SCREEN_TIMEOUT))
    }

    @Test fun refreshRateListInstallsInTheMiSettingsMainProcess() {
        val misettings = com.takekazex.hypertweak.settings.contract.MiSettingsSettingsKeys.PACKAGE
        assertTrue(names(PackageHookPlan.steps(misettings, misettings)).contains("RefreshRateListHooker"))
        assertTrue(PackageHookPlan.steps(misettings, "$misettings:remote").isEmpty())
        assertTrue(RuntimeSettingsGroups.owns(misettings, com.takekazex.hypertweak.settings.contract.MiSettingsSettingsKeys.KEY_MORE_REFRESH_RATES))
    }

    @Test fun perAppRefreshRatesInstallInMiSettingsAndPowerKeeperMainProcesses() {
        val keys = com.takekazex.hypertweak.settings.contract.MiSettingsSettingsKeys
        assertTrue(names(PackageHookPlan.steps(keys.PACKAGE, keys.PACKAGE)).contains("AppRefreshRateRowsHooker"))
        assertTrue(names(PackageHookPlan.steps(keys.POWERKEEPER_PACKAGE, keys.POWERKEEPER_PACKAGE)).contains("AppRefreshRateHooker"))
        assertFalse(names(PackageHookPlan.steps(keys.POWERKEEPER_PACKAGE, "${keys.POWERKEEPER_PACKAGE}:remote")).contains("AppRefreshRateHooker"))
        assertTrue(RuntimeSettingsGroups.owns(keys.PACKAGE, keys.KEY_PER_APP_REFRESH_RATES))
        assertTrue(RuntimeSettingsGroups.owns(keys.POWERKEEPER_PACKAGE, keys.KEY_PER_APP_REFRESH_RATES))
    }

    @Test fun appLockPinScrambleInstallsInTheSecurityCenterMainProcess() {
        val center = "com.miui.securitycenter"
        assertTrue(names(PackageHookPlan.steps(center, center)).contains("AppLockPinScrambleHooker"))
        assertFalse(names(PackageHookPlan.steps(center, "$center.remote")).contains("AppLockPinScrambleHooker"))
        assertTrue(RuntimeSettingsGroups.owns(center, com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys.KEY_SECURITY_CENTER_APP_LOCK_SCRAMBLE_PIN))
    }

    @Test fun screenshotStatusBarExclusionInstallsInTheScreenshotApp() {
        val screenshot = "com.miui.screenshot"
        val key = com.takekazex.hypertweak.settings.contract.ScreenshotSettingsKeys.KEY_SCREENSHOT_HIDE_STATUS_BAR
        assertTrue(names(PackageHookPlan.steps(screenshot, screenshot)).contains("ScreenshotHideStatusBarHooker"))
        assertTrue(RuntimeSettingsGroups.owns(screenshot, key))
        assertFalse(RuntimeSettingsGroups.owns("com.android.systemui", key))
    }

    @Test fun phraseLimitsInstallInTheProviderAndActivityProcess() {
        val pkg = PhraseSettingsKeys.PACKAGE
        assertEquals(listOf("PhraseLimitHooker"), names(PackageHookPlan.steps(pkg, pkg)))
        assertTrue(PackageHookPlan.steps(pkg, "$pkg:remote").isEmpty())
        assertTrue(RuntimeSettingsGroups.owns(pkg, PhraseSettingsKeys.KEY_UNLOCK_LIMITS))
        assertFalse(RuntimeSettingsGroups.owns("com.android.systemui", PhraseSettingsKeys.KEY_UNLOCK_LIMITS))
    }

    @Test fun aivsCoversEveryPackageProcessAndReceivesLiveSettings() {
        for (pkg in com.takekazex.hypertweak.settings.contract.AivsPathPolicy.packages) {
            for (process in listOf(pkg, "$pkg:remote", "$pkg:core")) {
                assertTrue(names(PackageHookPlan.steps(pkg, process)).contains("AivsDirectoryHooker"))
                assertTrue(com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups.forProcess(process)
                    .contains(com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups.PASSIVE_POLICIES))
            }
            assertTrue(com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups.owns(pkg,
                com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys.KEY_AIVS_REDIRECT))
        }
    }

    @Test fun userSelectedImePrecedesHostHooksAndUnknownHostsStayEmpty() {
        assertTrue(PackageHookPlan.steps("unknown", "unknown").isEmpty())
        assertEquals(listOf("AospImeHooker"), names(PackageHookPlan.steps("unknown", "unknown", true)))
        val plain = names(PackageHookPlan.steps("com.android.systemui", "com.android.systemui"))
        assertEquals(listOf("AospImeHooker") + plain,
            names(PackageHookPlan.steps("com.android.systemui", "com.android.systemui", true)))
        assertEquals(1, plain.count { it == "@icons" })
    }

    @Test fun systemServerChecksImeAfterBootHooksAndInstallsItOnlyWhenEnabled() {
        val boot = names(SystemServerHookPlan.steps(false))
        val ime = "AospImeSystemHooker"
        assertEquals("SystemServerReadinessHooker", boot.first())
        assertFalse(ime in boot)
        assertTrue("ForceScreenshotExtrasHooker" in boot)

        for (enabled in listOf(false, true)) {
            val observed = mutableListOf<String>()
            SystemServerHookPlan.install({
                assertEquals(boot, observed)
                enabled
            }) {
                observed += it.target.simpleName
            }
            assertEquals(if (enabled) boot + ime else boot, observed)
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

        val allServer = names(SystemServerHookPlan.steps(true))
        val earlyServer = names(SystemServerHookPlan.earlySteps(true))
        val deferredServer = names(SystemServerHookPlan.deferredSteps(true))
        assertTrue(earlyServer.isNotEmpty())
        assertTrue(deferredServer.isNotEmpty())
        assertEquals(allServer.size, earlyServer.size + deferredServer.size)
        assertEquals(allServer.toSet(), (earlyServer + deferredServer).toSet())
        assertTrue("SystemServerReadinessHooker" in earlyServer)
        assertTrue("PackageManagerHooker" in earlyServer)
    }

    @Test fun restartOnlyProcessesMatchShellScopes() {
        assertTrue(ProcessLifecycleHooks.isRestartOnlyProcess("com.xiaomi.phone"))
        assertTrue(ProcessLifecycleHooks.isRestartOnlyProcess("com.xiaomi.phone:remote"))
        assertTrue(ProcessLifecycleHooks.isRestartOnlyProcess("com.xiaomi.aon"))
        assertTrue(ProcessLifecycleHooks.isRestartOnlyProcess("com.xiaomi.aon:service"))
        assertFalse(ProcessLifecycleHooks.isRestartOnlyProcess("com.android.phone"))
        assertFalse(ProcessLifecycleHooks.isRestartOnlyProcess("com.android.systemui"))
    }
}
