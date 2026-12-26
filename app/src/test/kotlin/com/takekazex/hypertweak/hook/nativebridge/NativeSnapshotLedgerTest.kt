package com.takekazex.hypertweak.hook.nativebridge

import com.takekazex.hypertweak.settings.contract.BottomCornerActions
import com.takekazex.hypertweak.settings.contract.LauncherTitles
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

import org.junit.Assert.*
import org.junit.Test

class NativeSnapshotLedgerTest {
    @Test fun `launcher entries survive replay with separate component names and UTF16 titles`() {
        val names = mapOf("org.test/org.test.A" to "音乐🎧", "org.test/org.test.B" to "Notes")
        val raw = LauncherTitles.encode(names)
        val words = LauncherTitles.words(raw)
        val decoded = buildString {
            repeat(raw.length) { append((words[it / 4] ushr (16 * (it % 4))).toInt().toChar()) }
        }
        assertEquals(names, LauncherTitles.decode(decoded))
        val key = PlatformSettingsKeys.KEY_LAUNCHER_TITLES
        val stock = NativeRuleStateSnapshot(false, 3, false)
        val expanded = NativeRuleMutation.apply(stock, PlatformSettingsKeys.KEY_LAUNCHER_SHORTCUT_MANAGEMENT, true, 1)
        val named = NativeRuleMutation.apply(expanded, key, raw, 2)
        val cleared = NativeRuleMutation.apply(named, key, "", 3)
        for (snapshot in listOf(expanded, named, cleared)) {
            val saved = NativeSnapshotLedger().apply { offer(snapshot) }.save()
            assertEquals(snapshot, NativeSnapshotLedger().apply { restore(saved) }.latest())
            assertEquals(snapshot, NativeRuleStateSnapshot.read { snapshot.settingsValues() })
        }
        assertFalse(cleared.hasTitles)
        assertTrue(cleared.shortcutManagement)
        for (bad in listOf("a/b\t", "a/b\tname\na/b\tdup", "pkg\tbad", "a/b\t" + "x".repeat(65))) {
            assertNull(NativeRuleStateSnapshot.read { mapOf(key to bad) })
        }
    }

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

    @Test fun `same commit conflict is rejected but replay is allowed`() {
        val ledger = NativeSnapshotLedger()
        val current = NativeRuleStateSnapshot(false, 4, true, 1, 1)
        assertTrue(ledger.offer(current)); assertTrue(ledger.offer(current))
        assertFalse(ledger.offer(current.copy(hidden = true)))
        assertFalse(ledger.offer(current.copy(assistantWidgets = true)))
    }

    @Test fun `badge table hash matches the native fnv1a32`() {
        // Reference vectors of 32-bit FNV-1a, which the launcher payload computes over the same bytes.
        assertEquals(0x811c9dc5.toInt(), LauncherBadgeColors.fnv1a32(""))
        assertEquals(0xe40c292c.toInt(), LauncherBadgeColors.fnv1a32("a"))
        assertEquals(0xbf9cf968.toInt(), LauncherBadgeColors.fnv1a32("foobar"))
    }

}
