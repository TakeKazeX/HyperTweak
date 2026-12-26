package com.takekazex.hypertweak.hook.nativebridge

import com.takekazex.hypertweak.settings.contract.LauncherDesktopKeys
import com.takekazex.hypertweak.settings.contract.LauncherLayoutMargins
import com.takekazex.hypertweak.settings.contract.NativeDockGlassGeometry

import com.takekazex.hypertweak.settings.contract.BottomCornerActions
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys

/** A failed editor can leave a shadow map changed. Build the next transaction from the last ACK. */
internal object NativeRuleMutation {
    fun canMirror(snapshot: NativeRuleStateSnapshot, localEpoch: Long, localRevision: Long): Boolean =
        localEpoch == snapshot.epoch && localRevision == snapshot.revision

    fun apply(base: NativeRuleStateSnapshot, key: String, value: Any, revision: Long): NativeRuleStateSnapshot {
        val next = when (key) {
            LauncherDesktopKeys.KEY_ICON_THEME_MODE -> base.copy(iconThemeMode = value as Int, revision = revision)
            LauncherDesktopKeys.KEY_ICON_THEME_COLOR -> base.copy(iconThemeColor = value as Int, revision = revision)
            LauncherDesktopKeys.KEY_GRID -> base.copy(desktopGrid = value as Int, revision = revision)
            LauncherDesktopKeys.KEY_ICON_SIZE_PERCENT -> base.copy(iconPercent = requireNotNull(LauncherDesktopKeys.storedPercent(value as Int)) { "invalid icon percent" }, revision = revision)
            PlatformSettingsKeys.KEY_HIDE_RECENTS_CLEAR_BUTTON -> base.copy(hidden = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_OPENED_FOLDER_COLUMNS -> base.copy(columns = value as Int, revision = revision)
            PlatformSettingsKeys.KEY_CONTEXTUAL_SEARCH_LONG_PRESS -> base.copy(contextualSearch = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_ALLOW_ANDROID_WIDGETS_TO_ASSISTANT -> base.copy(assistantWidgets = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_XIAOAI_GESTURE_OPTIONS -> base.copy(xiaoaiOptions = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_ANDROID_WIDGET_STACK -> base.copy(widgetStack = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_FOLDER_STACK_PREVIEW -> base.copy(folderStack = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_RECENTS_CARD_HAPTIC -> base.copy(recentsHaptic = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_NATIVE_PAD_DOCK -> base.copy(nativePadDock = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_SMALL_WINDOW_MENU -> base.copy(smallWindowMenu = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU -> base.copy(shareAppMenu = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_SHORTCUT_MANAGEMENT -> base.copy(shortcutManagement = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_TITLES -> base.copy(titles = value as String, revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_WORKSPACE_LOOP -> base.copy(workspaceLoop = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_CENTER -> base.copy(recentsHeaderCenter = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_ICON -> base.copy(recentsHeaderHideIcon = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_TITLE -> base.copy(recentsHeaderHideTitle = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_BADGE_ICON_COLOR -> base.copy(badgeColor = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_CLOCK_WIDGET -> base.copy(clockWidget = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_FOLDER_LAUNCH_CLOSE -> base.copy(folderLaunchClose = value as Boolean, revision = revision)
            PlatformSettingsKeys.KEY_NATIVE_DOCK_GLASS -> base.copy(dockGlass = requireNotNull(NativeDockGlassGeometry.unpack(value as Int)) { "invalid Dock glass geometry" }.pack(), revision = revision)
            PlatformSettingsKeys.KEY_LAUNCHER_LAYOUT_MARGINS -> base.copy(layoutMargins = requireNotNull(LauncherLayoutMargins.unpack(value as Int)) { "invalid launcher layout margins" }.pack(), revision = revision)
            PlatformSettingsKeys.KEY_BOTTOM_CORNER_ACTIONS -> base.copy(
                bottomCorners = (value as Int).also { require(BottomCornerActions.valid(it)) }, revision = revision)
            else -> error("unsupported native setting")
        }
        require(LauncherDesktopKeys.validIconThemeMode(next.iconThemeMode) && LauncherDesktopKeys.validGrid(next.desktopGrid) && next.columns in 3..5 && next.revision >= 0 && LauncherDesktopKeys.validPercent(next.iconPercent))
        return next
    }
}
