package com.takekazex.hypertweak.ui.navigation

import com.takekazex.hypertweak.ui.page.Route
import com.takekazex.hypertweak.ui.page.camera.CameraWatermarkUnlockPage
import com.takekazex.hypertweak.ui.page.downloads.DownloadManagerPage
import com.takekazex.hypertweak.ui.page.glass.GlassTunerPage
import com.takekazex.hypertweak.ui.page.launcher.LauncherBackGesturePage
import com.takekazex.hypertweak.ui.page.launcher.LauncherRecentsPage
import com.takekazex.hypertweak.ui.page.platform.AospImePage
import com.takekazex.hypertweak.ui.page.platform.AospRestorePage
import com.takekazex.hypertweak.ui.page.platform.BluetoothPage
import com.takekazex.hypertweak.ui.page.platform.ExperimentalFeaturesPage
import com.takekazex.hypertweak.ui.page.platform.FreeformPage
import com.takekazex.hypertweak.ui.page.platform.GoogleServicesPage
import com.takekazex.hypertweak.ui.page.platform.HtmlViewerPage
import com.takekazex.hypertweak.ui.page.platform.PersonalAssistantPage
import com.takekazex.hypertweak.ui.page.platform.PowerKeeperPage
import com.takekazex.hypertweak.ui.page.platform.PurificationPage
import com.takekazex.hypertweak.ui.page.platform.SystemFrameworkPage
import com.takekazex.hypertweak.ui.page.platform.SystemSettingsPage
import com.takekazex.hypertweak.ui.page.securitycenter.PowerSavePage
import com.takekazex.hypertweak.ui.page.securitycenter.SecurityAppDetailsPage
import com.takekazex.hypertweak.ui.page.securitycenter.SecurityBatteryPage
import com.takekazex.hypertweak.ui.page.securitycenter.SecurityCenterPage
import com.takekazex.hypertweak.ui.page.securitycenter.SecurityChecksPage
import com.takekazex.hypertweak.ui.page.securitycenter.SecurityPrivacyPage
import com.takekazex.hypertweak.ui.page.securitycenter.SecuritySidebarPage
import com.takekazex.hypertweak.ui.page.systemui.controlcenter.ControlCenterCornerPage
import com.takekazex.hypertweak.ui.page.systemui.controlcenter.ControlCenterResizePage
import com.takekazex.hypertweak.ui.page.systemui.lockscreen.ChargingDetailPage
import com.takekazex.hypertweak.ui.page.systemui.lockscreen.LockscreenBottomTextPage
import top.yukonga.miuix.kmp.nav.core.NavController
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder

internal fun NavEntryBuilder.featuresPages(settings: NavigationSettings, navController: NavController) {
    with(settings) {
        routeEntry<Route.PackageManager> {
            com.takekazex.hypertweak.ui.page.platform.PackageManagerPage(onBack = { navController.pop() })
        }
        routeEntry<Route.Freeform> { FreeformPage(onBack = { navController.pop() }) }
        routeEntry<Route.SystemFramework> {
            SystemFrameworkPage(
                onBack = { navController.pop() },
                onNavigateToFreeform = { navController.navigateTo(Route.Freeform) },
                onNavigateToPackageManager = { navController.navigateTo(Route.PackageManager) },
            )
        }
        routeEntry<Route.AospRestore> {
            AospRestorePage(
                onBack = { navController.pop() },
                onNavigateToAospIme = { navController.navigateTo(Route.AospIme) },
            )
        }
        routeEntry<Route.SystemSettings> {
            SystemSettingsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.PersonalAssistant> {
            PersonalAssistantPage(onBack = { navController.pop() })
        }
        routeEntry<Route.Bluetooth> {
            BluetoothPage(onBack = { navController.pop() })
        }
        routeEntry<Route.PowerKeeper> {
            PowerKeeperPage(onBack = { navController.pop() })
        }
        routeEntry<Route.GameEnhance> {
            com.takekazex.hypertweak.ui.page.game.GameEnhancePage(
                onBack = { navController.pop() },
                onNavigateToGames = { navController.navigateTo(Route.GameEnhanceGames) },
            )
        }
        routeEntry<Route.GameEnhanceGames> {
            com.takekazex.hypertweak.ui.page.game.GameEnhanceGamesPage(onBack = { navController.pop() })
        }
        routeEntry<Route.SecurityCenter> {
            SecurityCenterPage(
                onBack = { navController.pop() },
                onNavigateToAppDetails = { navController.navigateTo(Route.SecurityAppDetails) },
                onNavigateToSidebar = { navController.navigateTo(Route.SecuritySidebar) },
                onNavigateToBattery = { navController.navigateTo(Route.SecurityBattery) },
                onNavigateToChecks = { navController.navigateTo(Route.SecurityChecks) },
                onNavigateToPrivacy = { navController.navigateTo(Route.SecurityPrivacy) },
            )
        }
        routeEntry<Route.SecurityAppDetails> {
            SecurityAppDetailsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.SecuritySidebar> {
            SecuritySidebarPage(onBack = { navController.pop() })
        }
        routeEntry<Route.SecurityBattery> {
            SecurityBatteryPage(
                onBack = { navController.pop() },
                onNavigateToPowerSave = { navController.navigateTo(Route.PowerSave) },
            )
        }
        routeEntry<Route.SecurityChecks> {
            SecurityChecksPage(onBack = { navController.pop() })
        }
        routeEntry<Route.SecurityPrivacy> {
            SecurityPrivacyPage(onBack = { navController.pop() })
        }
        routeEntry<Route.AospIme> {
            AospImePage(onBack = { navController.pop() })
        }
        routeEntry<Route.Phrase> {
            com.takekazex.hypertweak.ui.page.phrase.PhrasePage(onBack = { navController.pop() })
        }
        routeEntry<Route.Sms> {
            com.takekazex.hypertweak.ui.page.sms.SmsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.ScreenRecorder> {
            com.takekazex.hypertweak.ui.page.screenrecorder.ScreenRecorderPage(onBack = { navController.pop() })
        }
        routeEntry<Route.Screenshot> {
            com.takekazex.hypertweak.ui.page.screenshot.ScreenshotPage(onBack = { navController.pop() })
        }
        routeEntry<Route.DownloadManager> {
            DownloadManagerPage(onBack = { navController.pop() })
        }
        routeEntry<Route.GlassTuner> {
            GlassTunerPage(onBack = { navController.pop() })
        }
        routeEntry<Route.CameraWatermark> {
            CameraWatermarkUnlockPage(onBack = { navController.pop() })
        }
        routeEntry<Route.Flip> {
            com.takekazex.hypertweak.ui.page.flip.FlipPage(onBack = { navController.pop() })
        }
        routeEntry<Route.Market> {
            com.takekazex.hypertweak.ui.page.market.MarketPage(onBack = { navController.pop() })
        }
        routeEntry<Route.Community> {
            com.takekazex.hypertweak.ui.page.platform.CommunityPage(onBack = { navController.pop() })
        }
        routeEntry<Route.HtmlViewer> { HtmlViewerPage(onBack = { navController.pop() }) }
        routeEntry<Route.DefaultBrowser> {
            com.takekazex.hypertweak.ui.page.platform.DefaultBrowserPage(onBack = { navController.pop() })
        }
        routeEntry<Route.XiaomiSearch> {
            com.takekazex.hypertweak.ui.page.platform.XiaomiSearchPage(onBack = { navController.pop() })
        }
        routeEntry<Route.Purification> {
            PurificationPage(
                isCurrent = navController.backStack.lastOrNull() == Route.Purification,
                onBack = { navController.pop() },
                onNavigateToMarket = { navController.navigateTo(Route.Market) },
                onNavigateToCommunity = { navController.navigateTo(Route.Community) },
                onNavigateToHtmlViewer = { navController.navigateTo(Route.HtmlViewer) },
                onNavigateToDefaultBrowser = { navController.navigateTo(Route.DefaultBrowser) },
                onNavigateToXiaomiSearch = { navController.navigateTo(Route.XiaomiSearch) },
                onNavigateToShareMenuEditor = { navController.navigateTo(Route.ShareMenuEditor) },
                onNavigateToOpenWithEditor = { navController.navigateTo(Route.OpenWithEditor) },
            )
        }
        routeEntry<Route.ShareMenuEditor> {
            com.takekazex.hypertweak.ui.page.platform.ShareMenuEditorPage(
                kind = com.takekazex.hypertweak.ui.page.platform.ShareMenuKind.Share,
                onBack = { navController.pop() },
            )
        }
        routeEntry<Route.OpenWithEditor> {
            com.takekazex.hypertweak.ui.page.platform.ShareMenuEditorPage(
                kind = com.takekazex.hypertweak.ui.page.platform.ShareMenuKind.OpenWith,
                onBack = { navController.pop() },
            )
        }
        routeEntry<Route.GoogleServices> {
            GoogleServicesPage(onBack = { navController.pop() })
        }
        routeEntry<Route.ExperimentalFeatures> {
            ExperimentalFeaturesPage(
                onBack = { navController.pop() },
                onNavigateToGlassTuner = { navController.navigateTo(Route.GlassTuner) },
                onNavigateToControlCenterCorner = { navController.navigateTo(Route.ControlCenterCorner) },
                onNavigateToControlCenterResize = { navController.navigateTo(Route.ControlCenterResize) },
            )
        }
        routeEntry<Route.SystemLauncher> {
            com.takekazex.hypertweak.ui.page.launcher.SystemLauncherPage(
                onBack = { navController.pop() },
                onNavigateToDockBackground = { navController.navigateTo(Route.DockBackground) },
                onNavigateToDesktopIconSize = { navController.navigateTo(Route.DesktopIconSize) },
                onNavigateToRecents = { navController.navigateTo(Route.LauncherRecents) },
                onNavigateToBackGesture = { navController.navigateTo(Route.LauncherBackGesture) },
            )
        }
        routeEntry<Route.LauncherRecents> {
            LauncherRecentsPage(onBack = { navController.pop() })
        }
        routeEntry<Route.LauncherBackGesture> {
            LauncherBackGesturePage(onBack = { navController.pop() })
        }
        routeEntry<Route.DesktopIconSize> {
            com.takekazex.hypertweak.ui.page.launcher.DesktopIconSizePage(
                onBack = { navController.pop() },
                onTitles = { navController.navigateTo(Route.LauncherTitles) },
            )
        }
        routeEntry<Route.LauncherTitles> {
            com.takekazex.hypertweak.ui.page.launcher.LauncherTitlesPage(onBack = { navController.pop() })
        }
        routeEntry<Route.DockBackground> {
            com.takekazex.hypertweak.ui.page.glass.DockBackgroundPage(onBack = { navController.pop() })
        }
        routeEntry<Route.PowerSave> {
            PowerSavePage(onBack = { navController.pop() })
        }
        routeEntry<Route.ChargingDetail> {
            ChargingDetailPage(onBack = { navController.pop() })
        }
        routeEntry<Route.LockscreenBottomText> {
            LockscreenBottomTextPage(onBack = { navController.pop() })
        }
        routeEntry<Route.ControlCenterCorner> {
            ControlCenterCornerPage(onBack = { navController.pop() })
        }
        routeEntry<Route.ControlCenterResize> {
            ControlCenterResizePage(onBack = { navController.pop() })
        }
    }
}
