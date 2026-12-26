package com.takekazex.hypertweak.hook.nativebridge

import com.takekazex.hypertweak.settings.contract.LauncherDesktopKeys
import com.takekazex.hypertweak.settings.contract.LauncherLayoutMargins
import com.takekazex.hypertweak.settings.contract.NativeDockGlassGeometry

import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

/** Commit order, independent of transport replay revisions and publisher/classloader lifetime. */
internal class NativeSnapshotLedger {
    companion object {
        fun nextRevision(previous: Long, clock: Long): Long {
            require(previous in 0 until Long.MAX_VALUE && clock >= 0)
            return maxOf(previous + 1, clock)
        }
    }
    private var current: NativeRuleStateSnapshot? = null
    @Synchronized fun offer(next: NativeRuleStateSnapshot): Boolean {
        val old = current
        if (old != null) {
            if (next.epoch < old.epoch || (next.epoch == old.epoch && next.revision < old.revision)) return false
            if (next.epoch == old.epoch && next.revision == old.revision && next != old) return false
        }
        current = next
        return true
    }
    @Synchronized fun latest(): NativeRuleStateSnapshot? = current
    @Synchronized fun save(): Array<Any>? = current?.let {
        val base = arrayOf<Any>(it.hidden, it.columns, it.contextualSearch, it.revision, it.epoch, it.assistantWidgets, it.recentsHaptic, it.folderStack, it.widgetStack, it.xiaoaiOptions, it.iconPercent, it.desktopGrid, it.iconThemeMode, it.iconThemeColor)
        // Slot 14 was the retired icon-theme refresh switch. Trailing slots appear only
        // when they differ from their defaults, so an older generation still restores.
        when {
            it.shortcutManagement || it.hasTitles -> base + false + it.nativePadDock + it.dockGlass + it.smallWindowMenu + it.shareAppMenu + it.workspaceLoop +
                it.recentsHeaderCenter + it.recentsHeaderHideIcon + it.recentsHeaderHideTitle + it.badgeColor + it.folderLaunchClose +
                it.layoutMargins + it.clockWidget + it.bottomCorners + it.shortcutManagement + it.titles
            it.bottomCorners != 0 -> base + false + it.nativePadDock + it.dockGlass + it.smallWindowMenu + it.shareAppMenu + it.workspaceLoop +
                it.recentsHeaderCenter + it.recentsHeaderHideIcon + it.recentsHeaderHideTitle + it.badgeColor + it.folderLaunchClose + it.layoutMargins + it.clockWidget + it.bottomCorners
            it.clockWidget -> base + false + it.nativePadDock + it.dockGlass + it.smallWindowMenu + it.shareAppMenu + it.workspaceLoop +
                it.recentsHeaderCenter + it.recentsHeaderHideIcon + it.recentsHeaderHideTitle + it.badgeColor + it.folderLaunchClose + it.layoutMargins + true
            it.layoutMargins != LauncherLayoutMargins.DEFAULT_PACKED -> base + false + it.nativePadDock + it.dockGlass + it.smallWindowMenu + it.shareAppMenu + it.workspaceLoop +
                it.recentsHeaderCenter + it.recentsHeaderHideIcon + it.recentsHeaderHideTitle + it.badgeColor + it.folderLaunchClose + it.layoutMargins
            it.folderLaunchClose -> base + false + it.nativePadDock + it.dockGlass + it.smallWindowMenu + it.shareAppMenu + it.workspaceLoop +
                it.recentsHeaderCenter + it.recentsHeaderHideIcon + it.recentsHeaderHideTitle + it.badgeColor + true
            it.badgeColor -> base + false + it.nativePadDock + it.dockGlass + it.smallWindowMenu + it.shareAppMenu + it.workspaceLoop +
                it.recentsHeaderCenter + it.recentsHeaderHideIcon + it.recentsHeaderHideTitle + true
            it.recentsHeaderMode != 0 -> base + false + it.nativePadDock + it.dockGlass + it.smallWindowMenu + it.shareAppMenu + it.workspaceLoop +
                it.recentsHeaderCenter + it.recentsHeaderHideIcon + it.recentsHeaderHideTitle
            it.workspaceLoop -> base + false + it.nativePadDock + it.dockGlass + it.smallWindowMenu + it.shareAppMenu + true
            it.shareAppMenu -> base + false + it.nativePadDock + it.dockGlass + it.smallWindowMenu + true
            it.smallWindowMenu -> base + false + it.nativePadDock + it.dockGlass + true
            it.dockGlass != NativeDockGlassGeometry.DEFAULT_PACKED -> base + false + it.nativePadDock + it.dockGlass
            it.nativePadDock -> base + false + true
            else -> base
        }
    }
    fun restore(state: Any?) {
        val values = state as? Array<*> ?: return
        if (values.size !in 6..30 || values.any { it == null }) return
        NativeRuleStateSnapshot.read { mapOf(PlatformSettingsKeys.KEY_HIDE_RECENTS_CLEAR_BUTTON to values[0],
            PlatformSettingsKeys.KEY_OPENED_FOLDER_COLUMNS to values[1], PlatformSettingsKeys.KEY_CONTEXTUAL_SEARCH_LONG_PRESS to values[2],
            PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION to values[3], "prefs_epoch" to values[4], PlatformSettingsKeys.KEY_ALLOW_ANDROID_WIDGETS_TO_ASSISTANT to values[5],
            PlatformSettingsKeys.KEY_RECENTS_CARD_HAPTIC to (values.getOrNull(6) ?: false),
            PlatformSettingsKeys.KEY_FOLDER_STACK_PREVIEW to (values.getOrNull(7) ?: false),
            PlatformSettingsKeys.KEY_ANDROID_WIDGET_STACK to (values.getOrNull(8) ?: false),
            PlatformSettingsKeys.KEY_XIAOAI_GESTURE_OPTIONS to (values.getOrNull(9) ?: false),
            LauncherDesktopKeys.KEY_ICON_SIZE_PERCENT to (values.getOrNull(10) ?: -1),
            LauncherDesktopKeys.KEY_GRID to (values.getOrNull(11) ?: 0),
            LauncherDesktopKeys.KEY_ICON_THEME_MODE to (values.getOrNull(12) ?: 0),
            LauncherDesktopKeys.KEY_ICON_THEME_COLOR to (values.getOrNull(13) ?: LauncherDesktopKeys.DEFAULT_ICON_COLOR),
            PlatformSettingsKeys.KEY_NATIVE_PAD_DOCK to (values.getOrNull(15) ?: false),
            PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS to (values.getOrNull(16) ?: NativeDockGlassGeometry.DEFAULT_PACKED),
            PlatformSettingsKeys.KEY_LAUNCHER_SMALL_WINDOW_MENU to (values.getOrNull(17) ?: false),
            PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU to (values.getOrNull(18) ?: false),
            PlatformSettingsKeys.KEY_LAUNCHER_WORKSPACE_LOOP to (values.getOrNull(19) ?: false),
            PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_CENTER to (values.getOrNull(20) ?: false),
            PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_ICON to (values.getOrNull(21) ?: false),
            PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_TITLE to (values.getOrNull(22) ?: false),
            PlatformSettingsKeys.KEY_LAUNCHER_BADGE_ICON_COLOR to (values.getOrNull(23) ?: false),
            PlatformSettingsKeys.KEY_LAUNCHER_FOLDER_LAUNCH_CLOSE to (values.getOrNull(24) ?: false),
            PlatformSettingsKeys.KEY_LAUNCHER_CLOCK_WIDGET to (values.getOrNull(26) ?: false),
            PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS to (values.getOrNull(27) ?: 0),
            PlatformSettingsKeys.KEY_LAUNCHER_SHORTCUT_MANAGEMENT to (values.getOrNull(28) ?: false),
            PlatformSettingsKeys.KEY_LAUNCHER_TITLES to (values.getOrNull(29) ?: ""),
            PlatformSettingsKeys.KEY_LAUNCHER_LAYOUT_MARGINS to (values.getOrNull(25) ?: LauncherLayoutMargins.DEFAULT_PACKED)) }?.let(::offer)
    }
}
