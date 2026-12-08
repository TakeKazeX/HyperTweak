package com.takekazex.hypertweak.hook

import com.takekazex.hypertweak.settings.contract.FreeformSettingsKeys
import com.takekazex.hypertweak.hook.nativebridge.NativeRuleStateSnapshot
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsLedger
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsSnapshot
import com.takekazex.hypertweak.settings.contract.ScreenshotSettingsKeys

import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import com.takekazex.hypertweak.settings.contract.PackageManagerSettingsKeys
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import com.takekazex.hypertweak.settings.contract.BackGestureKeys

import com.takekazex.hypertweak.settings.contract.AppSettingsKeys

import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups as Groups
import org.junit.Assert.*
import org.junit.Test

class RuntimeSettingsRoutingTest {
    @Test fun bottomCornerActionsReachNativePublisherAssistantAndLensHosts() {
        val key = PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS
        val values = mapOf(key to (2 or (3 shl 3)))
        for (process in listOf("system_server", "com.android.systemui", "com.miui.home", "com.google.android.googlequicksearchbox")) {
            val target = Groups.target(process)
            val groups = Groups.forTarget(target)
            assertEquals(values, Groups.subset(target, values))
            assertEquals(values, RuntimeSettingsSnapshot.read(1, values, groups)?.values)
            assertNull(RuntimeSettingsSnapshot.read(1, mapOf(key to 7), groups))
        }
    }

    @Test fun volumeSwitchCountAndScopeReachBothOwnersAcrossDisableAndReset() {
        val enabled = PlatformSettingsKeys.KEY_VOLUME_KEY_STEP_ENABLED
        val values = mapOf<String, Any>(enabled to false,
            PlatformSettingsKeys.KEY_VOLUME_KEY_STEP_COUNT to 20,
            PlatformSettingsKeys.KEY_VOLUME_KEY_STEP_SCOPE to 0,
            PlatformSettingsKeys.KEY_VOLUME_FIRST_PRESS to true)
        for (process in listOf("system_server", "com.android.systemui")) {
            assertEquals(values, Groups.subset(Groups.target(process), values))
            val ledger = RuntimeSettingsLedger()
            assertTrue(ledger.accept(RuntimeSettingsSnapshot.read(1, values, setOf(Groups.VOLUME))!!))
            val restored = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
            assertEquals(false, restored.value(enabled))
            assertTrue(restored.accept(RuntimeSettingsSnapshot.read(2, emptyMap<String, Any>(), setOf(Groups.VOLUME))!!))
            assertNull(restored.value(enabled))
        }
    }

    @Test fun wifiSavedNetworksPositionRoutesToSettingsProcess() {
        val key = PlatformSettingsKeys.KEY_WIFI_SAVED_NETWORKS_ENTRY_POSITION
        val values = mapOf<String, Any>(key to 1)
        val target = Groups.target("com.android.settings")
        assertEquals(values, Groups.subset(target, values))
        val snapshot = RuntimeSettingsSnapshot.read(1, values)
        assertNotNull(snapshot)
        val ledger = RuntimeSettingsLedger()
        assertTrue(ledger.accept(snapshot!!))
        assertEquals(1, ledger.value(key))
    }

    @Test fun arbitraryKeyboardProcessesReceiveStyleDisableSelectionRemovalAndReset() {
        val keyboard = "org.example.keyboard"
        Groups.registerImeTargets(setOf(keyboard))
        for (process in listOf(keyboard, "$keyboard:ime", "system_server")) {
            val groups = Groups.forProcess(process)
            assertTrue(Groups.IME in groups)
            val target = Groups.target(process)
            val values = mapOf(
                PlatformSettingsKeys.KEY_AOSP_IME_ENABLED to true,
                PlatformSettingsKeys.KEY_AOSP_IME_PACKAGES to setOf(keyboard),
                PlatformSettingsKeys.KEY_AOSP_IME_RAISE_STYLE to 1,
                PlatformSettingsKeys.KEY_AOSP_IME_MIUI_IME_LIST to true,
            )
            assertEquals(values, Groups.subset(target, values + ("unowned" to true)))
            val ledger = RuntimeSettingsLedger()
            assertTrue(ledger.accept(RuntimeSettingsSnapshot.read(1, values, setOf(Groups.IME))!!))
            val replacement = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
            assertTrue(replacement.accept(RuntimeSettingsSnapshot.read(2,
                values + (PlatformSettingsKeys.KEY_AOSP_IME_ENABLED to false) +
                    (PlatformSettingsKeys.KEY_AOSP_IME_PACKAGES to emptySet<String>()), setOf(Groups.IME))!!))
            assertEquals(false, replacement.value(PlatformSettingsKeys.KEY_AOSP_IME_ENABLED))
            assertTrue(replacement.accept(RuntimeSettingsSnapshot.read(3, emptyMap<String, Any>(), setOf(Groups.IME))!!))
            assertNull(replacement.value(PlatformSettingsKeys.KEY_AOSP_IME_RAISE_STYLE))
            assertTrue(Groups.IME in Groups.forTarget(target))
        }
        assertNull(RuntimeSettingsSnapshot.read(4, mapOf(PlatformSettingsKeys.KEY_AOSP_IME_ENABLED to "true")))
        assertNull(RuntimeSettingsSnapshot.read(4, mapOf(PlatformSettingsKeys.KEY_AOSP_IME_RAISE_STYLE to 99)))
        assertNull(RuntimeSettingsSnapshot.read(4, mapOf(PlatformSettingsKeys.KEY_AOSP_IME_PACKAGES to keyboard)))
    }

    @Test fun policySwitchesReachNewProcessesAndRestoreDisableResetAfterUpgrade() {
        val routes = mapOf(
            "com.android.providers.downloads:remote" to PlatformSettingsKeys.KEY_BLOCK_DOWNLOAD_XL_LOG_DIR,
            "com.miui.guardprovider" to PlatformSettingsKeys.KEY_GUARD_PROVIDER_BLOCK_UPLOAD_APP_LIST,
            "com.milink.service:audio" to PlatformSettingsKeys.KEY_MILINK_BLOCK_HPPLAY_FILES,
            "com.android.phone" to PlatformSettingsKeys.KEY_DISABLE_VIDEO_RINGBACK,
            "com.android.thememanager" to PlatformSettingsKeys.KEY_ALLOW_THIRD_PARTY_THEME,
            "com.xiaomi.trustservice" to PlatformSettingsKeys.KEY_MITRUST_DISABLE_RISK_MONITORING,
            "system_server" to PlatformSettingsKeys.KEY_UNLOCK_THIRD_PARTY_DARK_MODE,
            "com.android.settings" to PlatformSettingsKeys.KEY_SETTINGS_GLOBAL_INTERFACE,
            "com.android.systemui" to SystemUiSettingsKeys.KEY_LOCKSCREEN_KEEP_NOTIFICATIONS,
        )
        for ((process, key) in routes) {
            val target = Groups.target(process)
            val groups = Groups.forProcess(process)
            assertTrue("$process/$key", Groups.POLICY_FEATURES in groups)
            assertTrue(Groups.owns(target, key))
            assertEquals(mapOf(key to true), Groups.subset(target, mapOf(key to true, "unowned" to true)))
            assertNull(RuntimeSettingsSnapshot.read(1, mapOf(key to "true"), groups))
            val on = RuntimeSettingsSnapshot.read(1, mapOf(key to true), groups)!!
            val ledger = RuntimeSettingsLedger()
            assertTrue(ledger.accept(on))
            val replacement = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
            assertEquals(true, replacement.value(key))
            assertTrue(replacement.accept(on.mutate(key, false, 2)!!))
            assertEquals(false, replacement.value(key))
            assertTrue(replacement.accept(RuntimeSettingsSnapshot.read(3, emptyMap<String, Any>(), groups)!!))
            assertNull(replacement.value(key))
            assertFalse(replacement.accept(on))
        }
        assertTrue(Groups.owns("com.android.settings", SystemUiSettingsKeys.KEY_NOTIFICATION_MORE_SETTINGS))
        assertTrue(Groups.PASSIVE_POLICIES in Groups.forProcess("com.android.providers.downloads.ui"))
        assertTrue(Groups.PASSIVE_POLICIES in Groups.forProcess("com.xiaomi.bluetooth:application"))
        assertTrue(Groups.owns("com.miui.powerkeeper", PlatformSettingsKeys.KEY_POWERKEEPER_BLOCK_WHITELIST_RESTORE))
    }

    @Test fun systemSharedUidOptionCanBeAddedToAnOldSnapshotAndRemovedAfterReload() {
        val parent = PackageManagerSettingsKeys.KEY_SHARED_UID
        val child = PackageManagerSettingsKeys.KEY_SYSTEM_SHARED_UID
        val groups = setOf(Groups.PACKAGE_MANAGER)
        val legacy = RuntimeSettingsSnapshot.read(1, mapOf(parent to true), groups)!!
        val ledger = RuntimeSettingsLedger().also { assertTrue(it.accept(legacy)) }
        assertNull(ledger.value(child))
        val enabled = legacy.mutate(child, true, 2)!!
        assertEquals(groups, ledger.changedGroups(enabled))
        assertTrue(ledger.accept(enabled))
        val reloaded = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
        assertTrue(reloaded.accept(enabled.mutate(parent, false, 3)!!))
        assertEquals(false, reloaded.value(parent))
        assertEquals(true, reloaded.value(child))
        assertTrue(reloaded.accept(RuntimeSettingsSnapshot.read(4, emptyMap<String, Any>(), groups)!!))
        assertNull(reloaded.value(parent))
        assertNull(reloaded.value(child))
    }

    @Test fun aospRestoreAndPackageManagerPublishSwitchesAndResetToTheirOwners() {
        val keys = mapOf(
            Groups.PACKAGE_MANAGER to PackageManagerSettingsKeys.keys.toList(),
            Groups.AOSP_INSTALLER to listOf(PlatformSettingsKeys.KEY_AOSP_PACKAGE_INSTALLER),
            Groups.AOSP_SYSTEM_UI to listOf(PlatformSettingsKeys.KEY_AOSP_POWER_MENU,
                PlatformSettingsKeys.KEY_AOSP_VOLUME_PANEL, PlatformSettingsKeys.KEY_AOSP_VOLUME_HAPTIC_MIUI,
                PlatformSettingsKeys.KEY_AOSP_CLIPBOARD_EDITOR, PlatformSettingsKeys.KEY_EXTEND_UNLOCK_FIX),
            Groups.AOSP_SECURITY to listOf(PlatformSettingsKeys.KEY_AOSP_APP_INFO_ENTRY,
                PlatformSettingsKeys.KEY_AOSP_APP_MANAGER_ENTRY),
        )
        for ((group, switches) in keys) {
            val ledger = RuntimeSettingsLedger()
            val on = RuntimeSettingsSnapshot.read(1, switches.associateWith { true }, setOf(group))!!
            assertTrue(ledger.accept(on))
            val replacement = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
            switches.forEach { key ->
                assertEquals(setOf(group), Groups.affected(key))
                assertEquals(true, replacement.value(key))
                assertNull(RuntimeSettingsSnapshot.read(2, mapOf(key to "true"), setOf(group)))
            }
            assertTrue(replacement.accept(RuntimeSettingsSnapshot.read(2, emptyMap<String, Any>(), setOf(group))!!))
            switches.forEach { assertNull(replacement.value(it)) }
            assertFalse(replacement.accept(on))
        }
        assertTrue(Groups.AOSP_INSTALLER in Groups.forProcess("system_server", true))
        assertTrue(Groups.AOSP_SYSTEM_UI in Groups.forProcess("com.android.systemui"))
        assertTrue(Groups.AOSP_SECURITY in Groups.forProcess("com.miui.securitycenter:ui"))
        assertTrue(Groups.PACKAGE_MANAGER in Groups.forProcess("system_server", true))
        assertFalse(Groups.PACKAGE_MANAGER in Groups.forProcess("com.android.systemui"))
        assertFalse(Groups.AOSP_INSTALLER in Groups.forProcess("com.android.systemui"))
    }

    @Test fun launcherShareSwitchReachesTheLauncherAndTheSystemServerRoute() {
        val key = PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU
        assertEquals(setOf(Groups.NATIVE, Groups.LAUNCHER_SHARE_ROUTE), Groups.affected(key))
        assertTrue(Groups.LAUNCHER_SHARE_ROUTE in Groups.forProcess("system_server", true))
        assertFalse(Groups.LAUNCHER_SHARE_ROUTE in Groups.forProcess("com.miui.home"))
        assertNull(RuntimeSettingsSnapshot.read(1, mapOf(key to "true"), setOf(Groups.LAUNCHER_SHARE_ROUTE)))
    }

    @Test fun darkModeScheduleRoutesOnlyToSystemServerAndRestoresAfterReplacementAndReset() {
        val key = PlatformSettingsKeys.KEY_DARK_MODE_IMMEDIATE_SCHEDULE
        val groups = setOf(Groups.DARK_MODE)
        assertEquals(groups, Groups.affected(key))
        assertTrue(Groups.DARK_MODE in Groups.forProcess("system_server", true))
        assertFalse(Groups.owns("com.android.systemui", key))
        assertFalse(Groups.owns("com.android.settings", key))
        assertNull(RuntimeSettingsSnapshot.read(1, mapOf(key to "true"), groups))
        val ledger = RuntimeSettingsLedger()
        val on = RuntimeSettingsSnapshot.read(1, mapOf(key to true), groups)!!
        assertTrue(ledger.accept(on))
        val replacement = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
        assertEquals(true, replacement.value(key))
        assertTrue(replacement.accept(on.mutate(key, false, 2)!!))
        assertEquals(false, replacement.value(key))
        assertTrue(replacement.accept(RuntimeSettingsSnapshot.read(3, emptyMap<String, Any>(), groups)!!))
        assertNull(replacement.value(key))
        assertFalse(replacement.accept(on))
    }

    @Test fun nativePickerSwitchesMigrateIndependentlyAndResetWithTheirOwnRoutes() {
        val legacy = PlatformSettingsKeys.KEY_NATIVE_PICKER
        val photo = PlatformSettingsKeys.KEY_NATIVE_PHOTO_PICKER
        val file = PlatformSettingsKeys.KEY_NATIVE_FILE_PICKER
        val groups = setOf(Groups.NATIVE_PHOTO_PICKER, Groups.NATIVE_FILE_PICKER)
        assertEquals(groups, Groups.affected(legacy))
        assertEquals(setOf(Groups.NATIVE_PHOTO_PICKER), Groups.affected(photo))
        assertEquals(setOf(Groups.NATIVE_FILE_PICKER), Groups.affected(file))
        assertTrue(Groups.forProcess("system_server", true).containsAll(groups))
        assertEquals(setOf(Groups.NATIVE_FILE_PICKER), Groups.forProcess("com.android.photopicker"))
        assertFalse(Groups.owns("com.android.photopicker", photo))
        assertFalse(Groups.owns("com.android.providers.media.module", file))
        for (key in listOf(legacy, photo, file)) {
            assertNull(RuntimeSettingsSnapshot.read(1, mapOf(key to "true"), groups))
        }
        val ledger = RuntimeSettingsLedger().also {
            it.restore(arrayOf<Any>(1L, hashMapOf(legacy to true), arrayListOf("system.native_picker")))
        }
        assertEquals(true, ledger.value(legacy))
        fun enabled(key: String) = com.takekazex.hypertweak.settings.contract.NativePickerSettings.enabled(
            ledger.value(key) as? Boolean, ledger.value(legacy) as? Boolean ?: false)
        val on = RuntimeSettingsSnapshot.read(2, mapOf(legacy to true), groups)!!
        assertTrue(ledger.accept(on))
        assertTrue(enabled(photo))
        assertTrue(enabled(file))
        val replacement = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
        assertEquals(true, replacement.value(legacy))
        val photoOff = on.mutate(photo, false, 3)!!
        assertEquals(setOf(Groups.NATIVE_PHOTO_PICKER), ledger.changedGroups(photoOff))
        assertTrue(ledger.accept(photoOff))
        assertFalse(enabled(photo))
        assertTrue(enabled(file))
        assertTrue(ledger.accept(photoOff.mutate(file, false, 4)!!))
        assertFalse(enabled(file))
        assertTrue(ledger.accept(RuntimeSettingsSnapshot.read(5, emptyMap<String, Any>(), groups)!!))
        assertFalse(enabled(photo))
        assertFalse(enabled(file))
        assertFalse(ledger.accept(on))
    }

    @Test fun settingsAiEntriesAreIndependentAndSurviveUpgradeDisableAndReset() {
        val model = PlatformSettingsKeys.KEY_SETTINGS_ONDEVICE_MODEL_ENTRY
        val gemini = PlatformSettingsKeys.KEY_SETTINGS_GEMINI_ENTRY
        val group = setOf(Groups.SETTINGS_AI)
        for (key in listOf(model, gemini)) {
            assertEquals(group, Groups.affected(key))
            assertTrue(Groups.SETTINGS_AI in Groups.forProcess("com.android.settings"))
            assertTrue(Groups.subset("com.android.systemui", mapOf(key to true)).isEmpty())
            assertNull(RuntimeSettingsSnapshot.read(1, mapOf(key to 1), group))
        }
        val ledger = RuntimeSettingsLedger().also {
            it.restore(arrayOf<Any>(1L, hashMapOf("icon_duo_enabled" to true)))
        }
        val enabled = RuntimeSettingsSnapshot.read(2, mapOf(model to true, gemini to true), group)!!
        assertTrue(Groups.SETTINGS_AI in ledger.changedGroups(enabled))
        assertTrue(ledger.accept(enabled))
        val replacement = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
        val geminiOff = enabled.mutate(gemini, false, 3)!!
        assertTrue(replacement.accept(geminiOff))
        assertEquals(true, replacement.value(model))
        assertEquals(false, replacement.value(gemini))
        val reset = RuntimeSettingsSnapshot.read(4, emptyMap<String, Any>(), group)!!
        assertEquals(group, replacement.changedGroups(reset))
        assertTrue(replacement.accept(reset))
        assertNull(replacement.value(model))
        assertNull(replacement.value(gemini))
        assertFalse(replacement.accept(enabled))
    }

    @Test fun forceScreenshotRoutesOnlyToSystemServerAndSurvivesReplacementAndReset() {
        val key = PlatformSettingsKeys.KEY_FORCE_SCREENSHOT
        val groups = setOf(Groups.FORCE_SCREENSHOT)
        assertEquals(groups, Groups.affected(key))
        assertTrue(Groups.owns("android", key))
        assertFalse(Groups.owns("com.miui.screenshot", key))
        assertFalse(Groups.owns("com.android.systemui", key))
        assertNull(RuntimeSettingsSnapshot.read(1, mapOf(key to 1), groups))
        val ledger = RuntimeSettingsLedger()
        val on = RuntimeSettingsSnapshot.read(1, mapOf(key to true), groups)!!
        assertTrue(ledger.accept(on))
        val replacement = RuntimeSettingsLedger()
        replacement.restore(ledger.save())
        assertEquals(true, replacement.value(key))
        assertTrue(replacement.accept(on.mutate(key, false, 2)!!))
        assertEquals(false, replacement.value(key))
        assertTrue(replacement.accept(RuntimeSettingsSnapshot.read(3, emptyMap<String, Any>(), groups)!!))
        assertNull(replacement.value(key))
        assertFalse(replacement.accept(on))
    }

    @Test fun securityDockSettingsMigrateDisableAndResetTogether() {
        val enabledKey = PlatformSettingsKeys.KEY_SECURITY_CENTER_DOCK_UNLIMITED_PINNED
        val limitKey = PlatformSettingsKeys.KEY_SECURITY_CENTER_DOCK_PREDICT_LIMIT
        val displayKey = PlatformSettingsKeys.KEY_SECURITY_CENTER_DOCK_UNLIMITED_PREDICTIONS
        val group = setOf(Groups.SECURITY_DOCK)
        assertEquals(group, Groups.affected(enabledKey))
        assertEquals(group, Groups.affected(limitKey))
        assertEquals(group, Groups.affected(displayKey))
        assertNull(RuntimeSettingsSnapshot.read(1, mapOf(displayKey to 1), group))
        assertTrue(Groups.SECURITY_DOCK in Groups.forProcess("com.miui.securitycenter:ui"))
        assertEquals("com.miui.securitycenter", Groups.target("com.miui.securitycenter:ui"))
        assertEquals("com.miui.securitycenter:ui", com.takekazex.hypertweak.hook.rules.securitycenter.sidebar.SecurityCenterDockHost.PROCESS)
        assertFalse(Groups.SECURITY_DOCK in Groups.forProcess("com.miui.home"))
        assertTrue(Groups.subset("com.miui.guardprovider", mapOf(enabledKey to true, limitKey to 15)).isEmpty())
        for (invalid in listOf(-1, 16, "8", 8L)) {
            assertNull(RuntimeSettingsSnapshot.read(1, mapOf(limitKey to invalid), group))
        }
        assertNull(RuntimeSettingsSnapshot.read(1, mapOf(enabledKey to "true"), group))
        val ledger = RuntimeSettingsLedger().also {
            it.restore(arrayOf<Any>(1L, hashMapOf("icon_duo_enabled" to true)))
        }
        val on = RuntimeSettingsSnapshot.read(2, mapOf(enabledKey to true, displayKey to true, limitKey to 0), group)!!
        assertTrue(Groups.SECURITY_DOCK in ledger.changedGroups(on))
        assertTrue(ledger.accept(on))
        val migrated = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
        assertEquals(0, migrated.value(limitKey))
        assertEquals(true, migrated.value(displayKey))
        val off = RuntimeSettingsSnapshot.read(3, mapOf(enabledKey to false, limitKey to 15), group)!!
        assertEquals(group, migrated.changedGroups(off))
        assertTrue(migrated.accept(off))
        val reset = RuntimeSettingsSnapshot.read(4, emptyMap<String, Any>(), group)!!
        assertEquals(group, migrated.changedGroups(reset))
        assertTrue(migrated.accept(reset))
        assertNull(migrated.value(limitKey))
        assertNull(migrated.value(displayKey))
    }

    @Test fun sharePanelReachesBothManifestProcessesAndSurvivesUpgradeDisableAndReset() {
        val key = PlatformSettingsKeys.KEY_SHARE_PANEL_SHOW_ALL
        assertEquals(setOf(Groups.SHARE_PANEL), Groups.forProcess("com.android.intentresolver"))
        assertEquals(setOf(Groups.SHARE_PANEL), Groups.forProcess("com.android.intentresolver:chooser"))
        assertEquals(setOf(Groups.SHARE_PANEL), Groups.affected(key))
        assertTrue(Groups.subset("com.miui.gallery", mapOf(key to true)).isEmpty())
        assertNull(RuntimeSettingsSnapshot.read(1, mapOf(key to "true"), setOf(Groups.SHARE_PANEL)))
        val ledger = RuntimeSettingsLedger().also {
            it.restore(arrayOf<Any>(1L, hashMapOf("icon_duo_enabled" to true)))
        }
        val enabled = RuntimeSettingsSnapshot.read(2, mapOf(key to true), setOf(Groups.SHARE_PANEL))!!
        assertTrue(Groups.SHARE_PANEL in ledger.changedGroups(enabled))
        assertTrue(ledger.accept(enabled))
        val restored = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
        assertEquals(true, restored.value(key))
        val disabled = RuntimeSettingsSnapshot.read(3, mapOf(key to false), setOf(Groups.SHARE_PANEL))!!
        assertEquals(setOf(Groups.SHARE_PANEL), restored.changedGroups(disabled))
        assertTrue(restored.accept(disabled))
        val reset = RuntimeSettingsSnapshot.read(4, emptyMap<String, Any>(), setOf(Groups.SHARE_PANEL))!!
        assertEquals(setOf(Groups.SHARE_PANEL), restored.changedGroups(reset))
        assertTrue(restored.accept(reset))
        assertNull(restored.value(key))
    }

    @Test fun appDetailsSettingsMigrateAndResetWithoutLeakingToOtherPackages() {
        val keys = setOf(
            AppSettingsKeys.KEY_APP_DETAILS_ICON_LAUNCH,
            AppSettingsKeys.KEY_APP_DETAILS_HIDE_REPORT,
            AppSettingsKeys.KEY_APP_DETAILS_ALLOW_DISABLE,
            AppSettingsKeys.KEY_APP_DETAILS_MORE_INFO,
            AppSettingsKeys.KEY_APP_DETAILS_NAMED_SHARE,
            AppSettingsKeys.KEY_APP_LINK_MANAGEMENT,
        )
        val values = keys.associateWith { true }
        keys.forEach { key ->
            assertEquals(setOf(Groups.APP_DETAILS), Groups.affected(key))
            assertNull(RuntimeSettingsSnapshot.read(1, mapOf(key to "true"), setOf(Groups.APP_DETAILS)))
        }
        assertEquals(values, Groups.subset("com.miui.securitycenter", values))
        assertTrue(Groups.subset("com.android.settings", values).isEmpty())
        assertTrue(Groups.subset("com.miui.guardprovider", values).isEmpty())
        val ledger = RuntimeSettingsLedger().also {
            it.restore(arrayOf<Any>(1L, hashMapOf("icon_duo_enabled" to true)))
        }
        val enabled = RuntimeSettingsSnapshot.read(2, values, setOf(Groups.APP_DETAILS))!!
        assertTrue(Groups.APP_DETAILS in ledger.changedGroups(enabled))
        assertTrue(ledger.accept(enabled))
        val restored = RuntimeSettingsLedger().also { it.restore(ledger.save()) }
        keys.forEach { assertEquals(true, restored.value(it)) }
        val reset = RuntimeSettingsSnapshot.read(3, emptyMap<String, Any>(), setOf(Groups.APP_DETAILS))!!
        assertEquals(setOf(Groups.APP_DETAILS), restored.changedGroups(reset))
        assertTrue(restored.accept(reset))
        keys.forEach { assertNull(restored.value(it)) }
    }

    @Test fun recentsGestureBarSwitchUsesSystemUiSnapshotAndReset() {
        val key = PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR_RECENTS
        assertEquals(setOf(Groups.GESTURE_BAR_UI, Groups.GESTURE_BAR), Groups.affected(key))
        assertEquals(mapOf(key to true), Groups.subset("com.android.systemui", mapOf(key to true)))
        assertEquals(mapOf(key to true), Groups.subset("android", mapOf(key to true)))
        val ledger = RuntimeSettingsLedger()
        assertTrue(ledger.accept(RuntimeSettingsSnapshot.read(1, mapOf(key to true), setOf(Groups.GESTURE_BAR_UI))!!))
        val reset = RuntimeSettingsSnapshot.read(2, emptyMap<String, Any>(), setOf(Groups.GESTURE_BAR_UI))!!
        assertEquals(setOf(Groups.GESTURE_BAR_UI, Groups.GESTURE_BAR), ledger.changedGroups(reset))
        assertTrue(ledger.accept(reset))
        assertNull(ledger.value(key))
    }

    @Test fun launcherGestureBarSwitchReachesSystemUiAndResetsWithItsGroup() {
        val key = PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR_LAUNCHER
        // Only SystemUI draws the bar, so the desktop switch has exactly one destination.
        assertEquals(setOf(Groups.GESTURE_BAR_UI), Groups.affected(key))
        assertEquals(mapOf(key to true), Groups.subset("com.android.systemui", mapOf(key to true)))
        assertTrue(Groups.subset("android", mapOf(key to true)).isEmpty())
        val ledger = RuntimeSettingsLedger()
        assertTrue(ledger.accept(RuntimeSettingsSnapshot.read(1, mapOf(key to true), setOf(Groups.GESTURE_BAR_UI))!!))
        assertEquals(true, ledger.value(key))
        val reset = RuntimeSettingsSnapshot.read(2, emptyMap<String, Any>(), setOf(Groups.GESTURE_BAR_UI))!!
        assertEquals(setOf(Groups.GESTURE_BAR_UI), ledger.changedGroups(reset))
        assertTrue(ledger.accept(reset))
        assertNull(ledger.value(key))
    }

    @Test fun freeformAcceptsSettingsAfterUpgradeAndRoutesResetToBothHosts() {
        val values = FreeformSettingsKeys.keys.associateWith { true }
        assertEquals(values, Groups.subset("android", values))
        assertEquals(values, Groups.subset("com.android.systemui", values))
        assertTrue(Groups.subset("com.miui.home", values).isEmpty())
        val aicrKeys = FreeformSettingsKeys.copyDirectKeys + FreeformSettingsKeys.KEY_JUMP
        assertEquals(values.filterKeys { it in aicrKeys }, Groups.subset("com.xiaomi.aicr", values))
        assertEquals(setOf(Groups.AICR_FREEFORM), Groups.forProcess("com.xiaomi.aicr:cognitionService")
            .intersect(setOf(Groups.AICR_FREEFORM, Groups.FREEFORM)))
        assertFalse(Groups.owns("system_freeform_bubble"))
        val retired = RuntimeSettingsSnapshot.read(1, mapOf("system_freeform_bubble" to true), setOf(Groups.FREEFORM))!!
        assertTrue(retired.values.isEmpty())

        val previous = RuntimeSettingsLedger()
        val previousGroups = setOf(Groups.VOLUME)
        val groups = previousGroups + Groups.FREEFORM
        assertTrue(previous.accept(RuntimeSettingsSnapshot.read(1, emptyMap<String, Any>(), previousGroups)!!))
        val ledger = RuntimeSettingsLedger()
        ledger.restore(previous.save())
        assertFalse(ledger.owns(FreeformSettingsKeys.KEY_COUNT))
        assertNull(RuntimeSettingsSnapshot.read(2, mapOf(FreeformSettingsKeys.KEY_COUNT to 256), groups))
        val enabled = RuntimeSettingsSnapshot.read(2, values, groups)!!
        assertEquals(setOf(Groups.FREEFORM, Groups.AICR_FREEFORM), ledger.changedGroups(enabled))
        assertTrue(ledger.accept(enabled))
        values.keys.forEach { assertEquals(true, ledger.value(it)) }

        val reset = RuntimeSettingsSnapshot.read(3, emptyMap<String, Any>(), groups)!!
        assertEquals(setOf(Groups.FREEFORM, Groups.AICR_FREEFORM), ledger.changedGroups(reset))
        assertTrue(ledger.accept(reset))
        values.keys.forEach { assertNull(ledger.value(it)) }
    }

    @Test fun allRegisteredPackagesNormalizeColonSubprocessesWithoutInventingUnknownRoutes() {
        Groups.targets.forEach { target ->
            assertEquals(target, Groups.target("$target:worker"))
            assertEquals(Groups.forTarget(target), Groups.forProcess("$target:worker"))
        }
        listOf("com.miui.securitycenter.remote", "com.miui.securitycenter.cache", "com.miui.securitycenter.power")
            .forEach { assertEquals(Groups.forTarget("com.miui.securitycenter"), Groups.forProcess("$it:worker")) }
        assertTrue(Groups.forProcess("com.google.android.gms.unstable").isEmpty())
        assertEquals(Groups.forTarget("com.android.providers.downloads"), Groups.forProcess("android.process.media"))
        for (process in listOf("com.milink.crossdeviceservice", "com.milink.crossdeviceservice.file",
            "com.xiaomi.vtcamera", "com.milink.service.persistent", "com.milink.runtime")) {
            assertEquals(Groups.forTarget("com.milink.service"), Groups.forProcess(process))
        }
        assertEquals(Groups.forTarget("com.android.thememanager"), Groups.forProcess("com.android.thememanager.aiicon"))
        assertTrue(Groups.forProcess("com.milink.unregistered:worker").isEmpty())
    }

    @Test fun everyExistingLiveRouteHasExplicitConsumersIncludingScreenshotEditorAndSystemServer() {
        assertEquals(setOf(Groups.SCREENSHOT), Groups.forProcess("com.miui.screenshot"))
        assertEquals(Groups.forProcess("com.miui.screenshot"), Groups.forProcess("com.miui.screenshot:photo_editor"))
        assertEquals(setOf(Groups.POWER_BUTTON, Groups.EXPERIMENTAL_CAPABILITIES, Groups.IME, Groups.BACK, Groups.VOLUME, Groups.FREEFORM, Groups.GESTURE_BAR, Groups.FORCE_SCREENSHOT, Groups.HTML_VIEWER_MILLET, Groups.DARK_MODE, Groups.NATIVE_PHOTO_PICKER, Groups.NATIVE_FILE_PICKER, Groups.AOSP_INSTALLER, Groups.LAUNCHER_SHARE_ROUTE, Groups.PACKAGE_MANAGER,
            Groups.GMS_RESTRICTIONS, Groups.PASSKEY, Groups.FCM, Groups.POLICY_FEATURES, Groups.FLIP_OUTER_SCREEN),
            Groups.forProcess("system_server", true))
        assertEquals(setOf(Groups.XMSF), Groups.forProcess("com.xiaomi.xmsf:push"))
        assertTrue(Groups.forProcess("com.miui.home").contains(Groups.NATIVE))
        assertTrue(Groups.forProcess("unrelated.package").isEmpty())
        // The paired recents switches reach both surface ownership and cached drawing policy.
        assertEquals(setOf(Groups.GESTURE_BAR, Groups.GESTURE_BAR_UI), Groups.affected(SystemUiSettingsKeys.KEY_GESTURE_BAR_ATTACH_TRANSITION))
        assertEquals(setOf(Groups.GESTURE_BAR_UI), Groups.affected(PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR))
        assertEquals(setOf(Groups.GESTURE_BAR_UI), Groups.affected(SystemUiSettingsKeys.KEY_GESTURE_BAR_RAISE_LAYOUT))
        // Idle auto-hide is drawn entirely inside SystemUI.
        assertEquals(setOf(Groups.GESTURE_BAR_UI), Groups.affected(SystemUiSettingsKeys.KEY_GESTURE_BAR_AUTO_HIDE))
        val systemUi = Groups.subset("com.android.systemui", mapOf(
            SystemUiSettingsKeys.KEY_GESTURE_BAR_ATTACH_TRANSITION to true,
            PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR to true,
            SystemUiSettingsKeys.KEY_GESTURE_BAR_RAISE_LAYOUT to true))
        assertEquals(setOf(SystemUiSettingsKeys.KEY_GESTURE_BAR_ATTACH_TRANSITION,
            PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR, SystemUiSettingsKeys.KEY_GESTURE_BAR_RAISE_LAYOUT),
            systemUi.keys)
        assertEquals(setOf(SystemUiSettingsKeys.KEY_GESTURE_BAR_ATTACH_TRANSITION),
            Groups.subset("android", mapOf(
                SystemUiSettingsKeys.KEY_GESTURE_BAR_ATTACH_TRANSITION to true,
                PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR to true)).keys)
        assertTrue(Groups.forProcess("com.android.systemui").contains(Groups.GESTURE_BAR_UI))
        assertTrue(Groups.forProcess("system_server", true).contains(Groups.GESTURE_BAR))
        assertFalse(Groups.forProcess("system_server", true).contains(Groups.GESTURE_BAR_UI))
    }
    @Test fun eachDestinationReceivesOnlyItsCompleteRegisteredSubset() {
        val values = mapOf<String, Any>(PlatformSettingsKeys.KEY_THREE_ISLANDS to true,
            ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME to true, ScreenshotSettingsKeys.KEY_SCREENSHOT_FRAME_EDITOR_MODE to 1,
            BackGestureKeys.KEY_BACK_GESTURE_ENABLED to true, PlatformSettingsKeys.KEY_VOLUME_KEY_STEP_COUNT to 50,
            "icon_duo_enabled" to true)
        val screenshot = Groups.subset("com.miui.screenshot", values)
        assertEquals(setOf(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME, ScreenshotSettingsKeys.KEY_SCREENSHOT_FRAME_EDITOR_MODE), screenshot.keys)
        val server = Groups.subset("android", values)
        assertTrue(server.containsKey(PlatformSettingsKeys.KEY_VOLUME_KEY_STEP_COUNT))
        assertTrue(server.containsKey(BackGestureKeys.KEY_BACK_GESTURE_ENABLED))
        assertFalse(server.containsKey(PlatformSettingsKeys.KEY_THREE_ISLANDS))
        assertFalse(server.containsKey("icon_duo_enabled"))
    }
    @Test fun oldGenerationSnapshotDoesNotInventDefaultsForNewlyMigratedDomains() {
        val legacy = arrayOf<Any>(11L, hashMapOf("icon_duo_enabled" to true))
        val ledger = RuntimeSettingsLedger().also { it.restore(legacy) }
        assertTrue(ledger.owns("icon_duo_enabled"))
        assertFalse(ledger.owns(PlatformSettingsKeys.KEY_HIDE_RECENTS_CLEAR_BUTTON))
        assertFalse(ledger.owns(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME))
        assertFalse(ledger.owns(BackGestureKeys.KEY_BACK_GESTURE_ENABLED))
        val updated = RuntimeSettingsSnapshot.read(12, mapOf(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME to true))!!
        assertTrue(ledger.accept(updated))
        assertTrue(ledger.owns(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME))
        assertEquals(true, ledger.value(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME))
    }
    @Test fun oldGenerationSnapshotWithRetiredGroupKeepsItsLiveDomains() {
        // The retired system_server Dock surface group and its key, saved by an older generation.
        val saved = arrayOf<Any>(11L, hashMapOf(PlatformSettingsKeys.KEY_VOLUME_KEY_STEP_COUNT to 30,
            "launcher_dock_background" to "6|1|0|94|10|36|28|110|100|100|0|0"), arrayListOf(Groups.VOLUME, "launcher.dock"))
        val ledger = RuntimeSettingsLedger().also { it.restore(saved) }
        assertEquals(30, ledger.value(PlatformSettingsKeys.KEY_VOLUME_KEY_STEP_COUNT))
        assertFalse(ledger.owns("launcher_dock_background"))
    }
    @Test fun processScopedSnapshotsSurviveReplacementWithoutClaimingOtherDomains() {
        val screenshot = RuntimeSettingsSnapshot.read(20, mapOf(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME to true), setOf(Groups.SCREENSHOT))!!
        val old = RuntimeSettingsLedger().also { it.accept(screenshot) }
        val current = RuntimeSettingsLedger().also { it.restore(old.save()) }
        assertTrue(current.owns(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME))
        assertFalse(current.owns(PlatformSettingsKeys.KEY_THREE_ISLANDS))
        assertFalse(current.accept(screenshot.copy(revision = 19)))
        val reset = RuntimeSettingsSnapshot.read(21, emptyMap<String, Any>(), setOf(Groups.SCREENSHOT))!!
        assertEquals(setOf(Groups.SCREENSHOT), current.changedGroups(reset))
        assertTrue(current.accept(reset))
        assertTrue(current.owns(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME))
        assertNull(current.value(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME))
    }
    @Test fun newlyMigratedGroupsAreAppliedEvenWhenTheirCommittedValuesAreAllDefaults() {
        val legacy = RuntimeSettingsLedger().also { it.restore(arrayOf<Any>(1L, hashMapOf("icon_duo_enabled" to true))) }
        val current = RuntimeSettingsSnapshot.read(2L, mapOf("icon_duo_enabled" to true))!!
        assertTrue(legacy.changedGroups(current).containsAll(setOf(Groups.NATIVE, Groups.BACK, Groups.SCREENSHOT)))
        val screenshot = RuntimeSettingsSnapshot.read(3L, emptyMap<String, Any>(), setOf(Groups.SCREENSHOT))!!
        assertNull(screenshot.mutate("icon_duo_enabled", false, 4L))
    }
    @Test fun nativePayloadIdentityAndValuesSurviveTheUnifiedSnapshotAndGenerationHandoff() {
        val native = NativeRuleStateSnapshot(true, 5, true, 23L, 2L, true)
        val snapshot = RuntimeSettingsSnapshot.read(41L, native.settingsValues(), setOf(Groups.NATIVE))!!
        val old = RuntimeSettingsLedger().also { it.accept(snapshot) }
        val restored = RuntimeSettingsLedger().also { it.restore(old.save()) }
        assertEquals(native, NativeRuleStateSnapshot.read { restored.latest()!!.values })
        assertEquals(setOf(Groups.NATIVE), restored.latest()!!.groups)
        assertFalse(restored.owns(BackGestureKeys.KEY_BACK_GESTURE_ENABLED))
    }
    @Test fun invalidScreenshotNativeAndBackConfigurationsAreRejectedBeforePublication() {
        assertNull(RuntimeSettingsSnapshot.read(1, mapOf(ScreenshotSettingsKeys.KEY_SCREENSHOT_FRAME_EDITOR_MODE to 2)))
        assertNull(RuntimeSettingsSnapshot.read(1, mapOf(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME to "true")))
        assertNull(RuntimeSettingsSnapshot.read(1, mapOf(PlatformSettingsKeys.KEY_OPENED_FOLDER_COLUMNS to 6)))
        assertNull(RuntimeSettingsSnapshot.read(1, mapOf(BackGestureKeys.KEY_BACK_GESTURE_ENABLED to "true")))
        assertNull(RuntimeSettingsSnapshot.read(1, emptyMap<String, Any>(), setOf("unregistered")))
    }
    @Test fun commonAcknowledgedMutationPreservesOtherDomainsWhileResetReplacesThemTogether() {
        val original = RuntimeSettingsSnapshot.read(1, mapOf(ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME to true,
            BackGestureKeys.KEY_BACK_GESTURE_ENABLED to true))!!
        val next = original.mutate(PlatformSettingsKeys.KEY_VOLUME_KEY_STEP_COUNT, 30, 2)!!
        assertEquals(true, next.values[ScreenshotSettingsKeys.KEY_SCREENSHOT_AUTO_FRAME])
        assertEquals(true, next.values[BackGestureKeys.KEY_BACK_GESTURE_ENABLED])
        assertEquals(setOf(Groups.VOLUME), Groups.changed(original.values, next.values))
        assertEquals(setOf(Groups.SCREENSHOT, Groups.BACK, Groups.VOLUME),
            Groups.changed(next.values, emptyMap()))
    }
}
