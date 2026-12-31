package com.takekazex.hypertweak.ui.navigation

import com.takekazex.hypertweak.ui.page.Route
import com.takekazex.hypertweak.ui.page.systemui.AodIconsPage
import com.takekazex.hypertweak.ui.page.systemui.SliderPercentagePage
import com.takekazex.hypertweak.ui.page.systemui.SuperIslandPage
import com.takekazex.hypertweak.ui.page.systemui.SystemUIPage
import com.takekazex.hypertweak.ui.page.systemui.SystemUiControlCenterPage
import com.takekazex.hypertweak.ui.page.systemui.SystemUiLockscreenPage
import com.takekazex.hypertweak.ui.page.systemui.SystemUiNavigationBarPage
import com.takekazex.hypertweak.ui.page.systemui.SystemUiVolumePanelPage
import com.takekazex.hypertweak.ui.page.systemui.controlcenter.ControlCenterIconRowsPage
import com.takekazex.hypertweak.ui.page.systemui.controlcenter.PrivacyExcludedAppsPage
import com.takekazex.hypertweak.ui.page.systemui.controlcenter.PrivacyIndicatorPage
import com.takekazex.hypertweak.ui.page.systemui.icon.CellularTypeNamesPage
import com.takekazex.hypertweak.ui.page.systemui.icon.IconOrderPage
import com.takekazex.hypertweak.ui.page.systemui.icon.IconTunerPage
import com.takekazex.hypertweak.ui.page.systemui.notification.MediaCardPage
import com.takekazex.hypertweak.ui.page.systemui.notification.NotificationGroupExemptionsPage
import com.takekazex.hypertweak.ui.page.systemui.notification.NotificationHeaderPage
import com.takekazex.hypertweak.ui.page.systemui.notification.NotificationPage
import com.takekazex.hypertweak.ui.page.systemui.notification.NotificationExpandedAppsPage
import com.takekazex.hypertweak.ui.page.systemui.notification.NotificationPinnedAppsPage
import top.yukonga.miuix.kmp.nav.core.NavController
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder

internal fun NavEntryBuilder.systemPages(settings: NavigationSettings, navController: NavController) {
    with(settings) {
        routeEntry<Route.PrivacyIndicator> {
            PrivacyIndicatorPage(
                onBack = { navController.pop() },
                onNavigateToExcludedApps = { navController.navigateTo(Route.PrivacyExcludedApps) },
            )
        }
        routeEntry<Route.PrivacyExcludedApps> {
            PrivacyExcludedAppsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.IconTuner> {
            IconTunerPage(
                onBack = { navController.pop() },
                onNavigateToIconOrder = { navController.navigateTo(Route.IconOrder) },
                onNavigateToIconRows = { navController.navigateTo(Route.ControlCenterIconRows) },
                onNavigateToTypeNames = { navController.navigateTo(Route.CellularTypeNames) },
            )
        }
        routeEntry<Route.CellularTypeNames> {
            CellularTypeNamesPage(onBack = { navController.pop() })
        }
        routeEntry<Route.ControlCenterIconRows> {
            ControlCenterIconRowsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.IconOrder> {
            IconOrderPage(onBack = { navController.pop() })
        }
        routeEntry<Route.SystemUi> {
            SystemUIPage(
                onBack = { navController.pop() },
                onNavigateToSuperIsland = { navController.navigateTo(Route.SuperIsland) },
                onNavigateToNotifications = { navController.navigateTo(Route.Notifications) },
                onNavigateToMediaCard = { navController.navigateTo(Route.MediaCard) },
                onNavigateToLockscreen = { navController.navigateTo(Route.SystemUiLockscreen) },
                onNavigateToControlCenter = { navController.navigateTo(Route.SystemUiControlCenter) },
                onNavigateToVolumePanel = { navController.navigateTo(Route.SystemUiVolumePanel) },
                onNavigateToNavigationBar = { navController.navigateTo(Route.SystemUiNavigationBar) },
                onNavigateToIconTuner = { navController.navigateTo(Route.IconTuner) },
                onNavigateToPrivacyIndicator = { navController.navigateTo(Route.PrivacyIndicator) },
            )
        }
        routeEntry<Route.SystemUiLockscreen> {
            SystemUiLockscreenPage(
                onBack = { navController.pop() },
                onNavigateToAodIcons = { navController.navigateTo(Route.AodIcons) },
                onNavigateToChargingDetail = { navController.navigateTo(Route.ChargingDetail) },
                onNavigateToLockscreenBottomText = { navController.navigateTo(Route.LockscreenBottomText) },
            )
        }
        routeEntry<Route.SystemUiControlCenter> {
            SystemUiControlCenterPage(
                onBack = { navController.pop() },
                onNavigateToSliderPercentage = { navController.navigateTo(Route.SliderPercentage) },
            )
        }
        routeEntry<Route.SystemUiVolumePanel> {
            SystemUiVolumePanelPage(onBack = { navController.pop() })
        }
        routeEntry<Route.SystemUiNavigationBar> {
            SystemUiNavigationBarPage(onBack = { navController.pop() })
        }
        routeEntry<Route.AodIcons> {
            AodIconsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.SliderPercentage> {
            SliderPercentagePage(onBack = { navController.pop() })
        }
        routeEntry<Route.Notifications> {
            NotificationPage(
                onBack = { navController.pop() },
                onNavigateToNotificationHeader = { navController.navigateTo(Route.NotificationHeader) },
                onNavigateToPinnedApps = { navController.navigateTo(Route.NotificationPinnedApps) },
                onNavigateToExpandedApps = { navController.navigateTo(Route.NotificationExpandedApps) },
                onNavigateToGroupExemptions = { navController.navigateTo(Route.NotificationGroupExemptions) },
            )
        }
        routeEntry<Route.MediaCard> {
            MediaCardPage(onBack = { navController.pop() })
        }
        routeEntry<Route.NotificationGroupExemptions> {
            NotificationGroupExemptionsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.NotificationPinnedApps> {
            NotificationPinnedAppsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.NotificationExpandedApps> {
            NotificationExpandedAppsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.NotificationHeader> {
            NotificationHeaderPage(onBack = { navController.pop() })
        }
        routeEntry<Route.SuperIsland> {
            SuperIslandPage(onBack = { navController.pop() })
        }
    }
}
