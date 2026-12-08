package com.takekazex.hypertweak.hook.nativebridge

import com.takekazex.hypertweak.settings.contract.BottomCornerActions
import com.takekazex.hypertweak.settings.contract.LauncherLayoutMargins
import com.takekazex.hypertweak.settings.contract.NativeDockGlassGeometry
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import org.junit.Assert.*
import org.junit.Test

class NativeSnapshotLedgerTest {
    @Test fun `independent bottom corner choices survive one native commit and hot reload`() {
        val stock = NativeRuleStateSnapshot(false, 3, false, revision = 1, clockWidget = true)
        val key = PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS
        val left = BottomCornerActions.withAction(0, false, BottomCornerActions.DEFAULT_ASSISTANT)
        val both = BottomCornerActions.withAction(left, true, BottomCornerActions.GOOGLE_LENS)
        val current = NativeRuleMutation.apply(stock, key, both, 2)
        assertEquals(BottomCornerActions.DEFAULT_ASSISTANT, BottomCornerActions.action(current.bottomCorners, false))
        assertEquals(BottomCornerActions.GOOGLE_LENS, BottomCornerActions.action(current.bottomCorners, true))
        for (snapshot in listOf(stock, current, NativeRuleMutation.apply(current, key, 0, 3))) {
            val saved = NativeSnapshotLedger().apply { offer(snapshot) }.save()
            assertEquals(snapshot, NativeSnapshotLedger().apply { restore(saved) }.latest())
        }
        assertNull(NativeRuleStateSnapshot.read { mapOf(key to 5) })
        assertNull(NativeRuleStateSnapshot.read { mapOf(key to 64) })
    }

    @Test fun `clock survives reload and defaults off for old generations`() {
        val old = NativeRuleStateSnapshot(false, 4, false, 10, 3, folderLaunchClose = true)
        val enabled = old.copy(clockWidget = true, revision = 11)
        for (snapshot in listOf(old, enabled, enabled.copy(clockWidget = false, revision = 12))) {
            val saved = NativeSnapshotLedger().apply { offer(snapshot) }.save()
            val restored = NativeSnapshotLedger().apply { restore(saved) }
            assertEquals(snapshot, restored.latest())
        }
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_LAUNCHER_CLOCK_WIDGET to 1) })
    }

    @Test fun `late daemon callback cannot undo a committed app snapshot`() {
        val ledger = NativeSnapshotLedger()
        val old = NativeRuleStateSnapshot(true, 4, false, 10, 3)
        val new = old.copy(columns = 5, revision = 11)
        assertTrue(ledger.offer(old)); assertTrue(ledger.offer(new))
        assertFalse(ledger.offer(old)); assertEquals(new, ledger.latest())
    }
    @Test fun `reset epoch can replace a larger previous commit identity`() {
        val ledger = NativeSnapshotLedger()
        assertTrue(ledger.offer(NativeRuleStateSnapshot(true, 5, true, 800, 3)))
        val reset = NativeRuleStateSnapshot(false, 3, false, 0, 4)
        assertTrue(ledger.offer(reset))
        assertFalse(ledger.offer(reset.copy(epoch = 3, revision = 900)))
        assertEquals(reset, ledger.latest())
    }
    @Test fun `same commit conflict is rejected but replay is allowed`() {
        val ledger = NativeSnapshotLedger()
        val current = NativeRuleStateSnapshot(false, 4, true, 1, 1)
        assertTrue(ledger.offer(current)); assertTrue(ledger.offer(current))
        assertFalse(ledger.offer(current.copy(hidden = true)))
        assertFalse(ledger.offer(current.copy(assistantWidgets = true)))
    }
    @Test fun `commit order survives a lower clock and cannot overflow`() {
        assertEquals(901, NativeSnapshotLedger.nextRevision(900, 1))
        assertEquals(1000, NativeSnapshotLedger.nextRevision(900, 1000))
        assertThrows(IllegalArgumentException::class.java) { NativeSnapshotLedger.nextRevision(Long.MAX_VALUE, 1) }
    }
    @Test fun `partial malformed metadata and invalid columns never become defaults`() {
        for (value in listOf<Any>(-1L, "1", 1)) assertNull(NativeRuleStateSnapshot.read {
            mapOf(PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION to value)
        })
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_OPENED_FOLDER_COLUMNS to 6) })
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_ALLOW_ANDROID_WIDGETS_TO_ASSISTANT to 1) })
    }
    @Test fun `replacement generation retains authority using framework transferable values`() {
        val previous = NativeSnapshotLedger()
        val committed = NativeRuleStateSnapshot(true, 5, true, 100, 3, assistantWidgets = true)
        previous.offer(committed)
        val replacement = NativeSnapshotLedger()
        replacement.restore(previous.save())
        assertFalse(replacement.offer(committed.copy(columns = 4, revision = 99)))
        assertEquals(committed, replacement.latest())
        replacement.restore(arrayOf<Any>(false, 3, false, "wrong", 5L))
        assertEquals(committed, replacement.latest())
    }
    @Test fun `Pad Dock survives reload and the retired icon bit stays retired`() {
        val stock = NativeRuleStateSnapshot(false, 3, false)
        val previous = NativeSnapshotLedger().apply { offer(stock) }
        val oldIconRefresh = previous.save()!! + true
        assertEquals(stock, NativeSnapshotLedger().apply { restore(oldIconRefresh) }.latest())
        val selected = stock.copy(nativePadDock = true, revision = 1)
        assertTrue(previous.offer(selected))
        assertEquals(selected, NativeSnapshotLedger().apply { restore(previous.save()) }.latest())
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_NATIVE_PAD_DOCK to "true") })
    }
    @Test fun `small window menu survives reload in its trailing slot`() {
        val stock = NativeRuleStateSnapshot(false, 3, false)
        val previous = NativeSnapshotLedger().apply { offer(stock) }
        val selected = stock.copy(smallWindowMenu = true, revision = 1)
        assertTrue(previous.offer(selected))
        assertEquals(18, previous.save()!!.size)
        assertEquals(selected, NativeSnapshotLedger().apply { restore(previous.save()) }.latest())
        assertEquals(selected.copy(smallWindowMenu = false, revision = 2),
            NativeRuleMutation.apply(selected, PlatformSettingsKeys.KEY_LAUNCHER_SMALL_WINDOW_MENU, false, 2))
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_LAUNCHER_SMALL_WINDOW_MENU to 1) })
    }
    @Test fun `share app menu survives reload in its trailing slot`() {
        val stock = NativeRuleStateSnapshot(false, 3, false)
        val previous = NativeSnapshotLedger().apply { offer(stock) }
        val selected = stock.copy(shareAppMenu = true, revision = 1)
        assertTrue(previous.offer(selected))
        assertEquals(19, previous.save()!!.size)
        assertEquals(selected, NativeSnapshotLedger().apply { restore(previous.save()) }.latest())
        val both = selected.copy(smallWindowMenu = true, revision = 2)
        assertTrue(previous.offer(both))
        assertEquals(both, NativeSnapshotLedger().apply { restore(previous.save()) }.latest())
        assertEquals(both.copy(shareAppMenu = false, revision = 3),
            NativeRuleMutation.apply(both, PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU, false, 3))
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU to 1) })
    }
    @Test fun `workspace loop survives reload in its trailing slot`() {
        val stock = NativeRuleStateSnapshot(false, 3, false)
        val previous = NativeSnapshotLedger().apply { offer(stock) }
        val selected = stock.copy(workspaceLoop = true, revision = 1)
        assertTrue(previous.offer(selected))
        assertEquals(20, previous.save()!!.size)
        assertEquals(selected, NativeSnapshotLedger().apply { restore(previous.save()) }.latest())
        val both = selected.copy(shareAppMenu = true, revision = 2)
        assertTrue(previous.offer(both))
        assertEquals(both, NativeSnapshotLedger().apply { restore(previous.save()) }.latest())
        assertEquals(both.copy(workspaceLoop = false, revision = 3),
            NativeRuleMutation.apply(both, PlatformSettingsKeys.KEY_LAUNCHER_WORKSPACE_LOOP, false, 3))
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_LAUNCHER_WORKSPACE_LOOP to 1) })
    }
    @Test fun `badge icon colour survives reload in its trailing slot`() {
        val stock = NativeRuleStateSnapshot(false, 3, false)
        val previous = NativeSnapshotLedger().apply { offer(stock) }
        val badge = stock.copy(badgeColor = true, recentsHeaderHideIcon = true, revision = 1)
        assertTrue(previous.offer(badge))
        assertEquals(24, previous.save()!!.size)
        assertEquals(badge, NativeSnapshotLedger().apply { restore(previous.save()) }.latest())
        assertEquals(badge.copy(badgeColor = false, revision = 2),
            NativeRuleMutation.apply(badge, PlatformSettingsKeys.KEY_LAUNCHER_BADGE_ICON_COLOR, false, 2))
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_LAUNCHER_BADGE_ICON_COLOR to 1) })
    }

    @Test fun `folder launch close survives reload in its trailing slot`() {
        val stock = NativeRuleStateSnapshot(false, 3, false)
        val previous = NativeSnapshotLedger().apply { offer(stock) }
        val close = stock.copy(folderLaunchClose = true, badgeColor = true, revision = 1)
        assertTrue(previous.offer(close))
        assertEquals(25, previous.save()!!.size)
        assertEquals(close, NativeSnapshotLedger().apply { restore(previous.save()) }.latest())
        assertEquals(close.copy(folderLaunchClose = false, revision = 2),
            NativeRuleMutation.apply(close, PlatformSettingsKeys.KEY_LAUNCHER_FOLDER_LAUNCH_CLOSE, false, 2))
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_LAUNCHER_FOLDER_LAUNCH_CLOSE to 1) })
    }

    @Test fun `badge table hash matches the native fnv1a32`() {
        // Reference vectors of 32-bit FNV-1a, which the launcher payload computes over the same bytes.
        assertEquals(0x811c9dc5.toInt(), LauncherBadgeColors.fnv1a32(""))
        assertEquals(0xe40c292c.toInt(), LauncherBadgeColors.fnv1a32("a"))
        assertEquals(0xbf9cf968.toInt(), LauncherBadgeColors.fnv1a32("foobar"))
    }

    @Test fun `recents header mode survives reload in its trailing slots`() {
        val stock = NativeRuleStateSnapshot(false, 3, false)
        val previous = NativeSnapshotLedger().apply { offer(stock) }
        val selected = stock.copy(recentsHeaderCenter = true, recentsHeaderHideTitle = true, revision = 1)
        assertEquals(5, selected.recentsHeaderMode)
        assertTrue(previous.offer(selected))
        assertEquals(23, previous.save()!!.size)
        assertEquals(selected, NativeSnapshotLedger().apply { restore(previous.save()) }.latest())
        val icon = selected.copy(recentsHeaderHideIcon = true, workspaceLoop = true, revision = 2)
        assertTrue(previous.offer(icon))
        assertEquals(7, icon.recentsHeaderMode)
        assertEquals(icon, NativeSnapshotLedger().apply { restore(previous.save()) }.latest())
        assertEquals(icon.copy(recentsHeaderCenter = false, revision = 3),
            NativeRuleMutation.apply(icon, PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_CENTER, false, 3))
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_ICON to 1) })
    }
    @Test fun `Dock glass geometry survives reload and rejects malformed values`() {
        val geometry = NativeDockGlassGeometry(height = 72, margin = 16, bottom = 8, radius = 24).pack()
        val stock = NativeRuleStateSnapshot(false, 3, false)
        val previous = NativeSnapshotLedger().apply { offer(stock) }
        assertEquals(14, previous.save()!!.size)
        val custom = stock.copy(dockGlass = geometry, revision = 1)
        assertTrue(previous.offer(custom))
        assertEquals(17, previous.save()!!.size)
        assertEquals(custom, NativeSnapshotLedger().apply { restore(previous.save()) }.latest())
        assertEquals(custom.copy(revision = 2, dockGlass = NativeDockGlassGeometry.DEFAULT_PACKED),
            NativeRuleMutation.apply(custom, PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS, NativeDockGlassGeometry.DEFAULT_PACKED, 2))
        assertTrue(runCatching { NativeRuleMutation.apply(custom, PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS, 0x8017, 2) }.isFailure)
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS to (65 shl 24)) })
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS to -1) })
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS to 1L) })
        assertEquals(NativeDockGlassGeometry.DEFAULT_PACKED, NativeRuleStateSnapshot.read { emptyMap<String, Any>() }!!.dockGlass)
    }
    @Test fun `adaptive Dock width rides in the geometry height byte`() {
        val adaptive = NativeDockGlassGeometry(height = 72, margin = 16, bottom = 8, radius = 24, adaptive = true)
        val packed = adaptive.pack()
        assertEquals(72 or 0x80 or (16 shl 8) or (8 shl 16) or (24 shl 24), packed)
        assertEquals(adaptive, NativeDockGlassGeometry.unpack(packed))
        assertEquals(adaptive.copy(adaptive = false), NativeDockGlassGeometry.unpack(packed and 0x80.inv()))
        assertEquals(packed, NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS to packed) }!!.dockGlass)
        assertEquals(packed, NativeRuleMutation.apply(NativeRuleStateSnapshot(false, 3, false),
            PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS, packed, 1).dockGlass)
        for (height in listOf(120, 121, 127)) for (enabled in listOf(false, true)) {
            val geometry = adaptive.copy(height = height, adaptive = enabled)
            assertEquals(geometry, NativeDockGlassGeometry.unpack(geometry.pack()))
        }
        assertTrue(runCatching { adaptive.copy(height = 128) }.isFailure)
        for (height in listOf(128, 150)) for (enabled in listOf(false, true)) {
            val clamped = adaptive.copy(height = 127, adaptive = enabled)
            val legacy = (clamped.pack() and 0x7f.inv()) or 0x8000 or (height and 0x7f)
            assertEquals(clamped, NativeDockGlassGeometry.unpack(legacy))
            assertEquals(clamped.pack(), NativeRuleStateSnapshot.read {
                mapOf(PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS to legacy)
            }!!.dockGlass)
            assertEquals(clamped.pack(), NativeRuleMutation.apply(NativeRuleStateSnapshot(false, 3, false),
                PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS, legacy, 1).dockGlass)
        }
        assertNull(NativeDockGlassGeometry.unpack(0x8097))
    }
    @Test fun `launcher layout margins survive reload in slot 25 and reject malformed values`() {
        val margins = LauncherLayoutMargins(top = -12, bottom = 40)
        val packed = margins.pack()
        assertEquals(0xf4 or (40 shl 8), packed)
        assertEquals(margins, LauncherLayoutMargins.unpack(packed))
        val stock = NativeRuleStateSnapshot(false, 3, false)
        val ledger = NativeSnapshotLedger().apply { offer(stock) }
        assertEquals(14, ledger.save()!!.size)
        val custom = stock.copy(layoutMargins = packed, revision = 1)
        assertTrue(ledger.offer(custom))
        assertEquals(26, ledger.save()!!.size)
        assertEquals(packed, ledger.save()!![25])
        assertEquals(custom, NativeSnapshotLedger().apply { restore(ledger.save()) }.latest())
        assertEquals(custom.copy(layoutMargins = 0, revision = 2),
            NativeRuleMutation.apply(custom, PlatformSettingsKeys.KEY_LAUNCHER_LAYOUT_MARGINS, 0, 2))
        assertTrue(runCatching { NativeRuleMutation.apply(custom, PlatformSettingsKeys.KEY_LAUNCHER_LAYOUT_MARGINS, 1 shl 16, 2) }.isFailure)
        assertNull(LauncherLayoutMargins.unpack(1 shl 16))
        // An out-of-range stored offset is clamped, never a rejected snapshot.
        val older = 0xd0 shl 8
        assertEquals(LauncherLayoutMargins(0, -32), LauncherLayoutMargins.unpack(older))
        assertEquals(LauncherLayoutMargins(0, -32).pack(),
            NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_LAUNCHER_LAYOUT_MARGINS to older) }!!.layoutMargins)
        assertEquals(LauncherLayoutMargins(0, 96), LauncherLayoutMargins.unpack(97 shl 8))
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_LAUNCHER_LAYOUT_MARGINS to -1) })
        assertNull(NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_LAUNCHER_LAYOUT_MARGINS to 1L) })
        assertEquals(0, NativeRuleStateSnapshot.read { emptyMap<String, Any>() }!!.layoutMargins)
    }
}
