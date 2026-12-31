package com.takekazex.hypertweak.ui.page

import top.yukonga.miuix.kmp.nav.core.NavKey

sealed interface Route : NavKey {
    data object Main : Route
    data object Appearance : Route
    data object ScopePrompts : Route
    data object BackupRestore : Route
    data object About : Route
    data object Credits : Route
    data object HiddenFeatures : Route
    data object AppShortcuts : Route
    data object PackageManager : Route
    data object Freeform : Route
    data object SystemFramework : Route
    data object AospRestore : Route
    data object SecurityCenter : Route
    data object AospIme : Route
    data object SystemLauncher : Route
    data object SystemUi : Route
    data object Phrase : Route
    data object Sms : Route
    data object ScreenRecorder : Route
    data object Screenshot : Route
    data object AodIcons : Route
    data object SliderPercentage : Route
    data object Notifications : Route
    data object MediaCard : Route
    data object NotificationHeader : Route
    data object NotificationPinnedApps : Route
    data object NotificationExpandedApps : Route
    data object NotificationGroupExemptions : Route
    data object DownloadManager : Route
    data object Market : Route
    data object Flip : Route
    data object Community : Route
    data object HtmlViewer : Route
    data object DefaultBrowser : Route
    data object ShareMenuEditor : Route
    data object OpenWithEditor : Route
    data object XiaomiSearch : Route
    data object Purification : Route
    data object SuperIsland : Route
    data object GoogleServices : Route
    data object PrivacyIndicator : Route
    data object PrivacyExcludedApps : Route
    data object IconTuner : Route
    data object IconOrder : Route
    data object CellularTypeNames : Route
    data object ControlCenterIconRows : Route
    data object GlassTuner : Route
    data object DesktopIconSize : Route
    data object LauncherTitles : Route
    data object DockBackground : Route
    data object ExperimentalFeatures : Route
    data object PowerSave : Route
    data object CameraWatermark : Route
    data object ChargingDetail : Route
    data object LockscreenBottomText : Route
    data object ControlCenterCorner : Route
    data object ControlCenterResize : Route
    data object Debug : Route
    data object DeveloperSettings : Route
    data object WirelessAdb : Route
    data object DebugLogs : Route
    data object DeviceInfo : Route
    data object BatteryInfo : Route
    data object Update : Route
    data object Search : Route
    data object SystemSettings : Route
    data object PersonalAssistant : Route
    data object Bluetooth : Route
    data object PowerKeeper : Route
    data object GameEnhance : Route
    data object GameEnhanceGames : Route
    data object SystemUiLockscreen : Route
    data object SystemUiControlCenter : Route
    data object SystemUiVolumePanel : Route
    data object SystemUiNavigationBar : Route
    data object LauncherRecents : Route
    data object LauncherBackGesture : Route
    data object SecurityAppDetails : Route
    data object SecuritySidebar : Route
    data object SecurityBattery : Route
    data object SecurityChecks : Route
    data object SecurityPrivacy : Route
}

/**
 * Stable string key for each route, used to persist the navigation back stack across process death
 * (see the `rememberSaveable` back stack in `HyperTweakNavContainer`). The mapping is explicit
 * rather than derived from the class name so it survives R8/obfuscation and a route rename.
 */
val Route.saveKey: String
    get() = when (this) {
        Route.Main -> "Main"
        Route.Appearance -> "Appearance"
        Route.ScopePrompts -> "ScopePrompts"
        Route.BackupRestore -> "BackupRestore"
        Route.About -> "About"
        Route.Credits -> "Credits"
        Route.HiddenFeatures -> "HiddenFeatures"
        Route.AppShortcuts -> "AppShortcuts"
        Route.PackageManager -> "PackageManager"
        Route.Freeform -> "Freeform"
        Route.SystemFramework -> "SystemFramework"
        Route.AospRestore -> "AospRestore"
        Route.SecurityCenter -> "SecurityCenter"
        Route.AospIme -> "AospIme"
        Route.SystemLauncher -> "SystemLauncher"
        Route.SystemUi -> "SystemUi"
        Route.Phrase -> "Phrase"
        Route.Sms -> "Sms"
        Route.ScreenRecorder -> "ScreenRecorder"
        Route.Screenshot -> "Screenshot"
        Route.AodIcons -> "AodIcons"
        Route.SliderPercentage -> "SliderPercentage"
        Route.Notifications -> "Notifications"
        Route.MediaCard -> "MediaCard"
        Route.NotificationHeader -> "NotificationHeader"
        Route.NotificationPinnedApps -> "NotificationPinnedApps"
        Route.NotificationExpandedApps -> "NotificationExpandedApps"
        Route.NotificationGroupExemptions -> "NotificationGroupExemptions"
        Route.DownloadManager -> "DownloadManager"
        Route.Market -> "Market"
        Route.Flip -> "Flip"
        Route.Community -> "Community"
        Route.HtmlViewer -> "HtmlViewer"
        Route.DefaultBrowser -> "DefaultBrowser"
        Route.ShareMenuEditor -> "ShareMenuEditor"
        Route.OpenWithEditor -> "OpenWithEditor"
        Route.XiaomiSearch -> "XiaomiSearch"
        Route.Purification -> "Purification"
        Route.SuperIsland -> "SuperIsland"
        Route.GoogleServices -> "GoogleServices"
        Route.PrivacyIndicator -> "PrivacyIndicator"
        Route.PrivacyExcludedApps -> "PrivacyExcludedApps"
        Route.IconTuner -> "IconTuner"
        Route.IconOrder -> "IconOrder"
        Route.ControlCenterIconRows -> "ControlCenterIconRows"
        Route.CellularTypeNames -> "CellularTypeNames"
        Route.GlassTuner -> "GlassTuner"
        Route.DesktopIconSize -> "DesktopIconSize"
        Route.LauncherTitles -> "LauncherTitles"
        Route.DockBackground -> "DockBackground"
        Route.CameraWatermark -> "CameraWatermark"
        Route.ExperimentalFeatures -> "ExperimentalFeatures"
        Route.PowerSave -> "PowerSave"
        Route.ChargingDetail -> "ChargingDetail"
        Route.LockscreenBottomText -> "LockscreenBottomText"
        Route.ControlCenterCorner -> "ControlCenterCorner"
        Route.ControlCenterResize -> "ControlCenterResize"
        Route.Debug -> "Debug"
        Route.DeveloperSettings -> "DeveloperSettings"
        Route.WirelessAdb -> "WirelessAdb"
        Route.DebugLogs -> "DebugLogs"
        Route.DeviceInfo -> "DeviceInfo"
        Route.BatteryInfo -> "BatteryInfo"
        Route.Update -> "Update"
        Route.Search -> "Search"
        Route.SystemSettings -> "SystemSettings"
        Route.PersonalAssistant -> "PersonalAssistant"
        Route.Bluetooth -> "Bluetooth"
        Route.PowerKeeper -> "PowerKeeper"
        Route.GameEnhance -> "GameEnhance"
        Route.GameEnhanceGames -> "GameEnhanceGames"
        Route.SystemUiLockscreen -> "SystemUiLockscreen"
        Route.SystemUiControlCenter -> "SystemUiControlCenter"
        Route.SystemUiVolumePanel -> "SystemUiVolumePanel"
        Route.SystemUiNavigationBar -> "SystemUiNavigationBar"
        Route.LauncherRecents -> "LauncherRecents"
        Route.LauncherBackGesture -> "LauncherBackGesture"
        Route.SecurityAppDetails -> "SecurityAppDetails"
        Route.SecuritySidebar -> "SecuritySidebar"
        Route.SecurityBattery -> "SecurityBattery"
        Route.SecurityChecks -> "SecurityChecks"
        Route.SecurityPrivacy -> "SecurityPrivacy"
    }

/** Inverse of [saveKey]; returns null for an unknown key so a stale save cannot crash restore. */
fun routeFromSaveKey(key: String): Route? = when (key) {
    "Main" -> Route.Main
    "Appearance" -> Route.Appearance
    "ScopePrompts" -> Route.ScopePrompts
    "BackupRestore" -> Route.BackupRestore
    "About" -> Route.About
    "Credits" -> Route.Credits
    "HiddenFeatures" -> Route.HiddenFeatures
    "AppShortcuts" -> Route.AppShortcuts
    "PackageManager" -> Route.PackageManager
    "Freeform" -> Route.Freeform
    "SystemFramework", "SystemEnhancements" -> Route.SystemFramework
    "AospRestore" -> Route.AospRestore
    "SecurityCenter" -> Route.SecurityCenter
    "AospIme" -> Route.AospIme
    "SystemLauncher" -> Route.SystemLauncher
    "SystemUi" -> Route.SystemUi
    "Phrase" -> Route.Phrase
    "Sms" -> Route.Sms
    "ScreenRecorder" -> Route.ScreenRecorder
    "Screenshot" -> Route.Screenshot
    "AodIcons" -> Route.AodIcons
    "SliderPercentage" -> Route.SliderPercentage
    "Notifications" -> Route.Notifications
    "MediaCard" -> Route.MediaCard
    "NotificationHeader" -> Route.NotificationHeader
    "NotificationPinnedApps" -> Route.NotificationPinnedApps
    "NotificationExpandedApps" -> Route.NotificationExpandedApps
    "NotificationGroupExemptions" -> Route.NotificationGroupExemptions
    "DownloadManager" -> Route.DownloadManager
    "Market" -> Route.Market
    "Flip" -> Route.Flip
    "Community" -> Route.Community
    "HtmlViewer" -> Route.HtmlViewer
    "DefaultBrowser" -> Route.DefaultBrowser
    "ShareMenuEditor" -> Route.ShareMenuEditor
    "OpenWithEditor" -> Route.OpenWithEditor
    "XiaomiSearch" -> Route.XiaomiSearch
    "Purification" -> Route.Purification
    "SuperIsland" -> Route.SuperIsland
    "GoogleServices" -> Route.GoogleServices
    "PrivacyIndicator" -> Route.PrivacyIndicator
    "PrivacyExcludedApps" -> Route.PrivacyExcludedApps
    "IconTuner" -> Route.IconTuner
    "IconOrder" -> Route.IconOrder
    "ControlCenterIconRows" -> Route.ControlCenterIconRows
    "CellularTypeNames" -> Route.CellularTypeNames
    "GlassTuner" -> Route.GlassTuner
    "DesktopIconSize" -> Route.DesktopIconSize
    "LauncherTitles" -> Route.LauncherTitles
    "DockBackground" -> Route.DockBackground
    "CameraWatermark" -> Route.CameraWatermark
    "ExperimentalFeatures" -> Route.ExperimentalFeatures
    "PowerSave" -> Route.PowerSave
    "ChargingDetail" -> Route.ChargingDetail
    "LockscreenBottomText" -> Route.LockscreenBottomText
    "ControlCenterCorner" -> Route.ControlCenterCorner
    "ControlCenterResize" -> Route.ControlCenterResize
    "Debug" -> Route.Debug
    "DeveloperSettings" -> Route.DeveloperSettings
    "WirelessAdb" -> Route.WirelessAdb
    "DebugLogs" -> Route.DebugLogs
    "DeviceInfo" -> Route.DeviceInfo
    "BatteryInfo" -> Route.BatteryInfo
    "Update" -> Route.Update
    "Search" -> Route.Search
    "SystemSettings" -> Route.SystemSettings
    "PersonalAssistant" -> Route.PersonalAssistant
    "Bluetooth" -> Route.Bluetooth
    "PowerKeeper" -> Route.PowerKeeper
    "GameEnhance" -> Route.GameEnhance
    "GameEnhanceGames" -> Route.GameEnhanceGames
    "SystemUiLockscreen" -> Route.SystemUiLockscreen
    "SystemUiControlCenter" -> Route.SystemUiControlCenter
    "SystemUiVolumePanel" -> Route.SystemUiVolumePanel
    "SystemUiNavigationBar" -> Route.SystemUiNavigationBar
    "LauncherRecents" -> Route.LauncherRecents
    "LauncherBackGesture" -> Route.LauncherBackGesture
    "SecurityAppDetails" -> Route.SecurityAppDetails
    "SecuritySidebar" -> Route.SecuritySidebar
    "SecurityBattery" -> Route.SecurityBattery
    "SecurityChecks" -> Route.SecurityChecks
    "SecurityPrivacy" -> Route.SecurityPrivacy
    else -> null
}
