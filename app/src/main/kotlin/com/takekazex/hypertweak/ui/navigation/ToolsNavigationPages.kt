package com.takekazex.hypertweak.ui.navigation

import com.takekazex.hypertweak.ui.page.Route
import com.takekazex.hypertweak.ui.page.app.AboutPage
import com.takekazex.hypertweak.ui.page.app.AppShortcutsPage
import com.takekazex.hypertweak.ui.page.app.AppearancePage
import com.takekazex.hypertweak.ui.page.app.BackupRestorePage
import com.takekazex.hypertweak.ui.page.app.CreditsPage
import com.takekazex.hypertweak.ui.page.app.ScopePromptsPage
import com.takekazex.hypertweak.ui.page.diagnostics.BatteryInfoPage
import com.takekazex.hypertweak.ui.page.diagnostics.DebugPage
import com.takekazex.hypertweak.ui.page.diagnostics.DeveloperSettingsPage
import com.takekazex.hypertweak.ui.page.diagnostics.DeviceInfoPage
import com.takekazex.hypertweak.ui.page.diagnostics.LogsPage
import com.takekazex.hypertweak.ui.page.diagnostics.WirelessAdbPage
import com.takekazex.hypertweak.ui.page.platform.HiddenFeaturesPage
import com.takekazex.hypertweak.ui.page.update.UpdatePage
import top.yukonga.miuix.kmp.nav.core.NavController
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder

internal fun NavEntryBuilder.toolsPages(settings: NavigationSettings, navController: NavController) {
    with(settings) {
        routeEntry<Route.Appearance> {
            AppearancePage(onBack = { navController.pop() })
        }
        routeEntry<Route.ScopePrompts> {
            ScopePromptsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.BackupRestore> {
            BackupRestorePage(
                onBack = { navController.pop() },
                onClearAllSettings = onClearAllSettings,
                onSettingsRestored = onSettingsRestored,
            )
        }
        routeEntry<Route.About> {
            AboutPage(
                onBack = { navController.pop() },
                onViewSourceCode = onViewSourceCode,
                onJoinTelegramGroup = onJoinTelegramGroup,
                onNavigateToCredits = { navController.navigateTo(Route.Credits) },
                onNavigateToDebug = { navController.navigateTo(Route.Debug) },
                onNavigateToUpdate = { navController.navigateTo(Route.Update) },
                updateManager = updateManager,
            )
        }
        routeEntry<Route.Update> {
            UpdatePage(
                onBack = { navController.pop() },
                manager = updateManager,
            )
        }
        routeEntry<Route.Credits> {
            CreditsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.HiddenFeatures> {
            HiddenFeaturesPage(
                onBack = { navController.pop() },
                onNavigateToDeveloperSettings = { navController.navigateTo(Route.DeveloperSettings) },
            )
        }
        routeEntry<Route.AppShortcuts> {
            AppShortcutsPage(
                onBack = { navController.pop() },
                onShortcutsChanged = onShortcutsChanged,
            )
        }
        routeEntry<Route.Debug> {
            DebugPage(
                onBack = { navController.pop() },
                onNavigateToLogs = { navController.navigateTo(Route.DebugLogs) },
                onNavigateToWirelessAdb = { navController.navigateTo(Route.WirelessAdb) },
                hotReloading = hotReloading,
                hotReloadTargets = hotReloadTargets,
                hotReloadReport = hotReloadReport,
                onHotReload = onHotReload,
                onRestartAllScopes = onRestartAllScopes,
            )
        }
        routeEntry<Route.DeveloperSettings> {
            DeveloperSettingsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.WirelessAdb> {
            WirelessAdbPage(onBack = { navController.pop() })
        }
        routeEntry<Route.DebugLogs> {
            LogsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.DeviceInfo> {
            DeviceInfoPage(
                onBack = { navController.pop() },
                onBatteryInfo = { navController.navigateTo(Route.BatteryInfo) },
            )
        }
        routeEntry<Route.BatteryInfo> {
            BatteryInfoPage(onBack = { navController.pop() })
        }
    }
}
