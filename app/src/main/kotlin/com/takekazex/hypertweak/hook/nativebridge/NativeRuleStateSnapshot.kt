package com.takekazex.hypertweak.hook.nativebridge

import com.takekazex.hypertweak.settings.contract.LauncherDesktopKeys
import com.takekazex.hypertweak.settings.contract.LauncherTitles
import com.takekazex.hypertweak.settings.contract.LauncherLayoutMargins
import com.takekazex.hypertweak.settings.contract.NativeDockGlassGeometry

import com.takekazex.hypertweak.settings.contract.BottomCornerActions
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

internal data class NativeRuleStateSnapshot(val hidden: Boolean, val columns: Int, val contextualSearch: Boolean,
    val revision: Long = 0, val epoch: Long = 0, val assistantWidgets: Boolean = false, val recentsHaptic: Boolean = false, val folderStack: Boolean = false, val widgetStack: Boolean = false, val xiaoaiOptions: Boolean = false, val iconPercent: Int = -1, val desktopGrid: Int = 0, val iconThemeMode: Int = 0, val iconThemeColor: Int = LauncherDesktopKeys.DEFAULT_ICON_COLOR,
    val nativePadDock: Boolean = false, val dockGlass: Int = NativeDockGlassGeometry.DEFAULT_PACKED,
    val smallWindowMenu: Boolean = false, val shareAppMenu: Boolean = false, val workspaceLoop: Boolean = false,
    val recentsHeaderCenter: Boolean = false, val recentsHeaderHideIcon: Boolean = false, val recentsHeaderHideTitle: Boolean = false,
    val badgeColor: Boolean = false, val folderLaunchClose: Boolean = false,
    val layoutMargins: Int = LauncherLayoutMargins.DEFAULT_PACKED, val clockWidget: Boolean = false,
    val bottomCorners: Int = 0, val shortcutManagement: Boolean = false, val titles: String = "") {
    val hasTitles: Boolean get() = titles.isNotEmpty()
    /** Native recents header mode: bit 0 center, bit 1 hide icon, bit 2 hide title. */
    val recentsHeaderMode: Int get() = (if (recentsHeaderCenter) 1 else 0) or (if (recentsHeaderHideIcon) 2 else 0) or (if (recentsHeaderHideTitle) 4 else 0)
    fun settingsValues(): Map<String, Any> = mapOf(
        PlatformSettingsKeys.KEY_HIDE_RECENTS_CLEAR_BUTTON to hidden, PlatformSettingsKeys.KEY_OPENED_FOLDER_COLUMNS to columns,
        PlatformSettingsKeys.KEY_CONTEXTUAL_SEARCH_LONG_PRESS to contextualSearch,
        PlatformSettingsKeys.KEY_ALLOW_ANDROID_WIDGETS_TO_ASSISTANT to assistantWidgets,
        PlatformSettingsKeys.KEY_RECENTS_CARD_HAPTIC to recentsHaptic,
        PlatformSettingsKeys.KEY_FOLDER_STACK_PREVIEW to folderStack,
        PlatformSettingsKeys.KEY_ANDROID_WIDGET_STACK to widgetStack,
        PlatformSettingsKeys.KEY_XIAOAI_GESTURE_OPTIONS to xiaoaiOptions,
        LauncherDesktopKeys.KEY_ICON_THEME_MODE to iconThemeMode,
        LauncherDesktopKeys.KEY_ICON_THEME_COLOR to iconThemeColor,
        LauncherDesktopKeys.KEY_GRID to desktopGrid,
        LauncherDesktopKeys.KEY_ICON_SIZE_PERCENT to iconPercent,
        PlatformSettingsKeys.KEY_NATIVE_PAD_DOCK to nativePadDock,
        PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS to dockGlass,
        PlatformSettingsKeys.KEY_LAUNCHER_SMALL_WINDOW_MENU to smallWindowMenu,
        PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU to shareAppMenu,
        PlatformSettingsKeys.KEY_LAUNCHER_SHORTCUT_MANAGEMENT to shortcutManagement,
        PlatformSettingsKeys.KEY_LAUNCHER_TITLES to titles,
        PlatformSettingsKeys.KEY_LAUNCHER_WORKSPACE_LOOP to workspaceLoop,
        PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_CENTER to recentsHeaderCenter,
        PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_ICON to recentsHeaderHideIcon,
        PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_TITLE to recentsHeaderHideTitle,
        PlatformSettingsKeys.KEY_LAUNCHER_BADGE_ICON_COLOR to badgeColor,
        PlatformSettingsKeys.KEY_LAUNCHER_CLOCK_WIDGET to clockWidget,
        PlatformSettingsKeys.KEY_LAUNCHER_FOLDER_LAUNCH_CLOSE to folderLaunchClose,
        PlatformSettingsKeys.KEY_LAUNCHER_LAYOUT_MARGINS to layoutMargins,
        PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS to bottomCorners,
        PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION to revision, "prefs_epoch" to epoch)
    companion object {
        val REPLAY_DELAYS_MS = longArrayOf(0, 250, 1_000, 3_000, 10_000)

        /** A complete authoritative read, or no publication; outages are never defaults. */
        fun read(readValues: () -> Map<String, *>): NativeRuleStateSnapshot? = runCatching {
            val values = readValues()
            val hidden = values[PlatformSettingsKeys.KEY_HIDE_RECENTS_CLEAR_BUTTON]
            val columns = values[PlatformSettingsKeys.KEY_OPENED_FOLDER_COLUMNS]
            val contextual = values[PlatformSettingsKeys.KEY_CONTEXTUAL_SEARCH_LONG_PRESS]
            val widgets = values[PlatformSettingsKeys.KEY_ALLOW_ANDROID_WIDGETS_TO_ASSISTANT]
            val xiaoaiOptions = values[PlatformSettingsKeys.KEY_XIAOAI_GESTURE_OPTIONS]
            val widgetStack = values[PlatformSettingsKeys.KEY_ANDROID_WIDGET_STACK]
            val stack = values[PlatformSettingsKeys.KEY_FOLDER_STACK_PREVIEW]
            val haptic = values[PlatformSettingsKeys.KEY_RECENTS_CARD_HAPTIC]
            val themeMode = values[LauncherDesktopKeys.KEY_ICON_THEME_MODE]
            val themeColor = values[LauncherDesktopKeys.KEY_ICON_THEME_COLOR]
            if ((themeMode != null && themeMode !is Int) || (themeColor != null && themeColor !is Int)) return null
            if (!LauncherDesktopKeys.validIconThemeMode(themeMode ?: 0)) return null
            val grid = values[LauncherDesktopKeys.KEY_GRID]
            val iconPercent = values[LauncherDesktopKeys.KEY_ICON_SIZE_PERCENT]
            val revision = values[PlatformSettingsKeys.KEY_NATIVE_RULE_REVISION]
            val epoch = values["prefs_epoch"]
            val nativePadDock = values[PlatformSettingsKeys.KEY_NATIVE_PAD_DOCK]
            if (nativePadDock != null && nativePadDock !is Boolean) return null
            val smallWindowMenu = values[PlatformSettingsKeys.KEY_LAUNCHER_SMALL_WINDOW_MENU]
            if (smallWindowMenu != null && smallWindowMenu !is Boolean) return null
            val shareAppMenu = values[PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU]
            if (shareAppMenu != null && shareAppMenu !is Boolean) return null
            val shortcutManagement = values[PlatformSettingsKeys.KEY_LAUNCHER_SHORTCUT_MANAGEMENT] ?: false
            val titles = values[PlatformSettingsKeys.KEY_LAUNCHER_TITLES] ?: ""
            if (shortcutManagement !is Boolean || titles !is String || LauncherTitles.decode(titles) == null) return null
            val workspaceLoop = values[PlatformSettingsKeys.KEY_LAUNCHER_WORKSPACE_LOOP]
            if (workspaceLoop != null && workspaceLoop !is Boolean) return null
            val headerCenter = values[PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_CENTER]
            val headerHideIcon = values[PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_ICON]
            val headerHideTitle = values[PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_TITLE]
            if ((headerCenter != null && headerCenter !is Boolean) || (headerHideIcon != null && headerHideIcon !is Boolean) ||
                (headerHideTitle != null && headerHideTitle !is Boolean)) return null
            val badgeColor = values[PlatformSettingsKeys.KEY_LAUNCHER_BADGE_ICON_COLOR]
            if (badgeColor != null && badgeColor !is Boolean) return null
            val bottomCorners = values[PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS] ?: 0
            if (bottomCorners !is Int || !BottomCornerActions.valid(bottomCorners)) return null
            val clockWidget = values[PlatformSettingsKeys.KEY_LAUNCHER_CLOCK_WIDGET]
            if (clockWidget != null && clockWidget !is Boolean) return null
            val folderLaunchClose = values[PlatformSettingsKeys.KEY_LAUNCHER_FOLDER_LAUNCH_CLOSE]
            if (folderLaunchClose != null && folderLaunchClose !is Boolean) return null
            val layoutMargins = values[PlatformSettingsKeys.KEY_LAUNCHER_LAYOUT_MARGINS]
            if (layoutMargins != null && layoutMargins !is Int) return null
            val resolvedMargins = LauncherLayoutMargins.unpack(layoutMargins ?: LauncherLayoutMargins.DEFAULT_PACKED)?.pack() ?: return null
            val dockGlass = values[PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS]
            if (dockGlass != null && dockGlass !is Int) return null
            val resolvedDockGlass = NativeDockGlassGeometry.unpack(dockGlass ?: NativeDockGlassGeometry.DEFAULT_PACKED)?.pack() ?: return null
            // Reject the whole snapshot on any type mismatch; a partial read is never a default.
            if ((grid != null && grid !is Int) || (iconPercent != null && iconPercent !is Int) || (xiaoaiOptions != null && xiaoaiOptions !is Boolean) || (widgetStack != null && widgetStack !is Boolean) || (stack != null && stack !is Boolean) || (hidden != null && hidden !is Boolean) || (columns != null && columns !is Int) ||
                (haptic != null && haptic !is Boolean) || (contextual != null && contextual !is Boolean) ||
                (widgets != null && widgets !is Boolean) || (revision != null && revision !is Long) ||
                (epoch != null && epoch !is Long)) return null
            // The guards above smart-cast each value to its checked type for the rest of the block.
            val resolvedColumns = columns ?: 3
            val resolvedRevision = revision ?: 0L
            val resolvedEpoch = epoch ?: 0L
            if (!LauncherDesktopKeys.validGrid(grid ?: 0) || resolvedRevision < 0L || resolvedEpoch < 0L || resolvedColumns !in 3..5) return null
            val resolvedPercent = LauncherDesktopKeys.storedPercent(iconPercent ?: -1) ?: return null
            NativeRuleStateSnapshot(hidden ?: false, resolvedColumns, contextual ?: false,
                resolvedRevision, resolvedEpoch, widgets ?: false, haptic ?: false, stack ?: false, widgetStack ?: false, xiaoaiOptions ?: false, resolvedPercent, grid ?: 0, themeMode ?: 0, themeColor ?: LauncherDesktopKeys.DEFAULT_ICON_COLOR, nativePadDock ?: false,
                resolvedDockGlass, smallWindowMenu ?: false, shareAppMenu ?: false, workspaceLoop ?: false,
                headerCenter ?: false, headerHideIcon ?: false, headerHideTitle ?: false, badgeColor ?: false, folderLaunchClose ?: false,
                resolvedMargins, clockWidget ?: false, bottomCorners, shortcutManagement, titles)
        }.getOrNull()
    }
}
