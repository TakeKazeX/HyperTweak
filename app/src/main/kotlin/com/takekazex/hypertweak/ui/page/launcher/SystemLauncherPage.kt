package com.takekazex.hypertweak.ui.page.launcher

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppServices
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import com.takekazex.hypertweak.ui.components.dialog.LocalRestartScopeHandled
import com.takekazex.hypertweak.ui.components.dialog.restartInProgress
import com.takekazex.hypertweak.ui.components.scope.MissingScopeCard
import com.takekazex.hypertweak.util.platform.PlatformLevel
import com.takekazex.hypertweak.util.restart.RestartScopeSelection

/** Launcher hub (Features → System Launcher); Recents and Back gesture live on subpages. */
@Composable
fun SystemLauncherPage(
    onBack: () -> Unit,
    onNavigateToDockBackground: () -> Unit,
    onNavigateToDesktopIconSize: () -> Unit,
    onNavigateToRecents: () -> Unit,
    onNavigateToBackGesture: () -> Unit,
) {
    val services = LocalAppServices.current
    val settingsStore = LocalAppSettingsStore.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val handleRestartedScopes = LocalRestartScopeHandled.current
    var xiaoaiOptions by rememberSaveable { mutableStateOf(settingsStore.launcher.xiaoaiGestureOptions()) }
    var widgetStack by rememberSaveable { mutableStateOf(settingsStore.launcher.androidWidgetStack()) }
    var smallWindowMenu by rememberStoredSetting(PlatformSettingsKeys.KEY_LAUNCHER_SMALL_WINDOW_MENU, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_SMALL_WINDOW_MENU, false)
    }
    var shareAppMenu by rememberStoredSetting(PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_SHARE_APP_MENU, false)
    }
    var workspaceLoop by rememberStoredSetting(PlatformSettingsKeys.KEY_LAUNCHER_WORKSPACE_LOOP, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_WORKSPACE_LOOP, false)
    }
    var badgeIconColor by rememberStoredSetting(PlatformSettingsKeys.KEY_LAUNCHER_BADGE_ICON_COLOR, settingsStore::putBoolean) {
        settingsStore.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_BADGE_ICON_COLOR, false)
    }
    var assistantWidgets by rememberSaveable { mutableStateOf(settingsStore.launcher.allowAndroidWidgetsToAssistant()) }

    AppScrollPage(
        title = stringResource(R.string.settings_launcher_section),
        onBack = onBack,
        backContentDescription = stringResource(R.string.icon_back),
    ) {
        MissingScopeCard("com.miui.home", "com.miui.voiceassist")

        if (PlatformLevel.isOs4) {
            AppSection(title = stringResource(R.string.settings_launcher_home_section)) {
                ArrowPreference(
                    title = stringResource(R.string.desktop_icon_title),
                    summary = stringResource(R.string.desktop_icon_entry_summary),
                    onClick = onNavigateToDesktopIconSize,
                )
                ArrowPreference(
                    title = stringResource(R.string.dock_title),
                    summary = stringResource(R.string.dock_summary),
                    onClick = onNavigateToDockBackground,
                )
                SwitchPreference(
                    checked = workspaceLoop,
                    onCheckedChange = { workspaceLoop = it },
                    title = stringResource(R.string.settings_launcher_workspace_loop_title),
                    summary = stringResource(R.string.settings_launcher_workspace_loop_summary),
                )
                SwitchPreference(
                    checked = badgeIconColor,
                    onCheckedChange = { badgeIconColor = it },
                    title = stringResource(R.string.settings_launcher_badge_icon_color_title),
                    summary = stringResource(R.string.settings_launcher_badge_icon_color_summary),
                )
                SwitchPreference(
                    checked = smallWindowMenu,
                    onCheckedChange = { smallWindowMenu = it },
                    title = stringResource(R.string.settings_launcher_small_window_menu_title),
                    summary = stringResource(R.string.settings_launcher_small_window_menu_summary),
                )
                SwitchPreference(
                    checked = shareAppMenu,
                    onCheckedChange = { shareAppMenu = it },
                    title = stringResource(R.string.settings_launcher_share_app_menu_title),
                    summary = stringResource(R.string.settings_launcher_share_app_menu_summary),
                )
            }
        }

        AppSection(title = stringResource(R.string.launcher_section_tasks_gestures)) {
            ArrowPreference(
                title = stringResource(R.string.settings_launcher_recents_section),
                summary = stringResource(R.string.launcher_recents_menu_summary),
                onClick = onNavigateToRecents,
            )
            if (PlatformLevel.isOs4) {
                ArrowPreference(
                    title = stringResource(R.string.back_gesture_section),
                    summary = stringResource(R.string.launcher_back_gesture_menu_summary),
                    onClick = onNavigateToBackGesture,
                )
            }
        }

        if (PlatformLevel.isOs4) {
            AppSection(title = stringResource(R.string.settings_launcher_widgets_section)) {
                SwitchPreference(
                    checked = assistantWidgets,
                    onCheckedChange = {
                        assistantWidgets = it
                        settingsStore.putBoolean(PlatformSettingsKeys.KEY_ALLOW_ANDROID_WIDGETS_TO_ASSISTANT, it)
                    },
                    title = stringResource(R.string.settings_assistant_android_widgets_title),
                    summary = stringResource(R.string.settings_assistant_android_widgets_summary),
                )
                SwitchPreference(
                    checked = widgetStack,
                    onCheckedChange = {
                        widgetStack = it
                        settingsStore.putBoolean(PlatformSettingsKeys.KEY_ANDROID_WIDGET_STACK, it)
                    },
                    title = stringResource(R.string.settings_android_widget_stack_title),
                    summary = stringResource(R.string.settings_android_widget_stack_summary),
                )
            }
        }

        AppSection(title = stringResource(R.string.settings_xiaoai_section)) {
            SwitchPreference(
                checked = xiaoaiOptions,
                onCheckedChange = {
                    xiaoaiOptions = it
                    settingsStore.putBoolean(PlatformSettingsKeys.KEY_XIAOAI_GESTURE_OPTIONS, it)
                },
                title = stringResource(R.string.settings_xiaoai_gesture_options_title),
                summary = stringResource(R.string.settings_xiaoai_gesture_options_summary),
            )
        }

        if (PlatformLevel.isOs4) {
            Spacer(Modifier.height(12.dp))
            AppSection {
                ArrowPreference(
                    title = stringResource(R.string.settings_opened_folder_restart_title),
                    summary = stringResource(R.string.settings_opened_folder_restart_summary),
                    enabled = !restartInProgress(RestartScopeSelection(miuiHome = true)),
                    onClick = {
                        settingsStore.flush()
                        services.restarts.restartScope(
                            context = context,
                            coroutineScope = coroutineScope,
                            selection = RestartScopeSelection(miuiHome = true),
                            onCompleted = { completed ->
                                handleRestartedScopes(completed)
                            },
                        )
                    },
                )
            }
        }
    }
}
