package com.takekazex.hypertweak.app

import android.content.Context
import com.takekazex.hypertweak.hook.XposedServiceManager
import com.takekazex.hypertweak.hook.nativebridge.NativeUpgradeManager
import com.takekazex.hypertweak.hook.nativebridge.NativeRuleConfig
import com.takekazex.hypertweak.settings.contract.*
import com.takekazex.hypertweak.util.restart.RestartUtils
import com.takekazex.hypertweak.util.platform.ShortcutUtils
import com.takekazex.hypertweak.util.diagnostics.WirelessDiagnostics
import com.takekazex.hypertweak.util.platform.PlatformLevel
import com.takekazex.hypertweak.util.platform.AnalyticsPackageControl
import com.takekazex.hypertweak.util.platform.SystemHelperControl
import com.takekazex.hypertweak.util.scope.ScopeManager
import com.takekazex.hypertweak.util.scope.ScopePromptStore
import io.github.libxposed.service.XposedService

/** App-process composition only; runtime managers remain the owners of their existing state. */
internal object DefaultAppServices : AppServicePorts {
    override val diagnostics = com.takekazex.hypertweak.util.diagnostics.DiagnosticCollector {
        com.takekazex.hypertweak.app.debug.DebugSettingsService.snapshot()
    }
    override val restarts = RestartUtils(PreferencesAppSettings::flush)
    override val shortcuts = ShortcutUtils(PreferencesAppSettings)
    override val wireless = WirelessDiagnostics { logger, enabled -> PreferencesAppSettings.putBoolean(logger.preference, enabled) }
    override val analytics = AnalyticsPackageControl
    override val systemHelper = SystemHelperControl(
        rememberDisabled = { disabled ->
            PreferencesAppSettings.putBoolean(PlatformSettingsKeys.KEY_SYSTEM_HELPER_DISABLED, disabled)
            PreferencesAppSettings.putBoolean(PlatformSettingsKeys.KEY_SYSTEM_HELPER_MANAGED, true)
        },
        desiredDisabled = {
            if (PreferencesAppSettings.getBoolean(PlatformSettingsKeys.KEY_SYSTEM_HELPER_MANAGED, false))
                PreferencesAppSettings.getBoolean(PlatformSettingsKeys.KEY_SYSTEM_HELPER_DISABLED, false)
            else null
        }
    )
    override val module: ModuleServicePort = XposedServiceManager
    override val nativeUpgrade: NativeUpgradePort = NativeUpgradeManager
    override val scopePrompts = ScopePromptStore(PreferencesAppSettings)
    override val scopes = ScopeManager(
        boundService = { XposedServiceManager.currentService?.let(::BoundScopeService) },
        launcherNeeded = {
            val settings = PreferencesAppSettings
            settings.launcher.desktopGrid() != 0 || settings.launcher.desktopIconPercent() != -1 ||
                settings.launcher.hideRecentsClearButton() ||
                settings.launcher.openedFolderColumns() != PlatformSettingsKeys.DEFAULT_OPENED_FOLDER_COLUMNS ||
                settings.backGesture.contextualSearchLongPress() ||
                (PlatformLevel.isOs4 && settings.getBoolean(PlatformSettingsKeys.KEY_HIDE_GESTURE_BAR_RECENTS, false)) ||
                (PlatformLevel.isOs4 && settings.getBoolean(PlatformSettingsKeys.KEY_NATIVE_PAD_DOCK, false)) ||
                (PlatformLevel.isOs4 && settings.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_SMALL_WINDOW_MENU, false)) ||
                (PlatformLevel.isOs4 && settings.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU, false)) ||
                (PlatformLevel.isOs4 && settings.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_WORKSPACE_LOOP, false)) ||
                (PlatformLevel.isOs4 && settings.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_CENTER, false)) ||
                (PlatformLevel.isOs4 && settings.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_ICON, false)) ||
                (PlatformLevel.isOs4 && settings.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_RECENTS_HEADER_HIDE_TITLE, false)) ||
                (PlatformLevel.isOs4 && settings.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_BADGE_ICON_COLOR, false)) ||
                (PlatformLevel.isOs4 && settings.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_FOLDER_LAUNCH_CLOSE, false)) ||
                (PlatformLevel.isOs4 && settings.getInt(PlatformSettingsKeys.KEY_LAUNCHER_LAYOUT_MARGINS, 0) != 0)
        }
    )
    override val nativeRules = object : NativeRulePublisher {
        override suspend fun desktopGridStatus(context: Context) = DesktopGridClient.query(context)
        override fun publish(context: Context, hideRecentsClearButton: Boolean, openedFolderColumns: Int?,
            contextualSearchLongPress: Boolean?, assistantWidgets: Boolean?, recentsHaptic: Boolean?,
            folderStack: Boolean?, widgetStack: Boolean?, xiaoaiOptions: Boolean?) {
            val settings = PreferencesAppSettings
            NativeRuleConfig.publish(context, hideRecentsClearButton,
                openedFolderColumns ?: settings.launcher.openedFolderColumns(),
                contextualSearchLongPress ?: settings.backGesture.contextualSearchLongPress(),
                assistantWidgets ?: settings.launcher.allowAndroidWidgetsToAssistant(),
                recentsHaptic ?: settings.launcher.recentsCardHaptic(),
                folderStack ?: settings.launcher.folderStackPreview(),
                widgetStack ?: settings.launcher.androidWidgetStack(),
                xiaoaiOptions ?: settings.launcher.xiaoaiGestureOptions())
        }
    }
}

private class BoundScopeService(private val delegate: XposedService) : ScopeService {
    override val scope: List<String> get() = delegate.scope
    override fun removeScope(packages: List<String>) { delegate.removeScope(packages) }
    override fun requestScope(packages: List<String>, listener: ScopeService.Listener) {
        delegate.requestScope(packages, object : XposedService.OnScopeEventListener {
            override fun onScopeRequestApproved(approved: List<String>) = listener.onScopeRequestApproved(approved)
            override fun onScopeRequestFailed(message: String) = listener.onScopeRequestFailed(message)
        })
    }
}
