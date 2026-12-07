package com.takekazex.hypertweak.ui.page.platform

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppScrollPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.components.scope.MissingScopeCard
import com.takekazex.hypertweak.ui.page.home.ApplicationIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.takekazex.hypertweak.ui.chrome.BasicComponent
import com.takekazex.hypertweak.ui.chrome.SwitchPreference

private const val MISHARE = "com.miui.mishare.connectivity"
private const val TAPLUS = "com.miui.contentextension"
private const val VOICE_ASSIST = "com.miui.voiceassist"
private const val AICR = "com.xiaomi.aicr"
private const val SETTINGS = "com.android.settings"
private const val QSB = "com.android.quicksearchbox"

/** Every switch that hands a Xiaomi-Browser-pinned web link to Android's default browser. */
@Composable
internal fun DefaultBrowserPage(onBack: () -> Unit) {
    val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    AppScrollPage(
        title = stringResource(R.string.default_browser_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.settings_system_ui_back),
        scrollState = scrollState,
    ) {
        MissingScopeCard(MISHARE, TAPLUS, VOICE_ASSIST, AICR, SETTINGS, QSB)
        CurrentDefaultBrowser()
        val settings = LocalAppSettingsStore.current
        var mishare by rememberStoredSetting(PlatformSettingsKeys.KEY_MISHARE_DEFAULT_BROWSER, settings::putBoolean) { settings.getBoolean(PlatformSettingsKeys.KEY_MISHARE_DEFAULT_BROWSER, false) }
        var taplus by rememberStoredSetting(PlatformSettingsKeys.KEY_TAPLUS_DEFAULT_BROWSER, settings::putBoolean) { settings.getBoolean(PlatformSettingsKeys.KEY_TAPLUS_DEFAULT_BROWSER, false) }
        var xiaoaiScreen by rememberStoredSetting(PlatformSettingsKeys.KEY_XIAOAI_SCREEN_DEFAULT_BROWSER, settings::putBoolean) { settings.getBoolean(PlatformSettingsKeys.KEY_XIAOAI_SCREEN_DEFAULT_BROWSER, false) }
        var xiaoaiRecommend by rememberStoredSetting(PlatformSettingsKeys.KEY_XIAOAI_RECOMMEND_DEFAULT_BROWSER, settings::putBoolean) { settings.getBoolean(PlatformSettingsKeys.KEY_XIAOAI_RECOMMEND_DEFAULT_BROWSER, false) }
        var copyDirect by rememberStoredSetting(PlatformSettingsKeys.KEY_AICR_COPY_DIRECT_DEFAULT_BROWSER, settings::putBoolean) { settings.getBoolean(PlatformSettingsKeys.KEY_AICR_COPY_DIRECT_DEFAULT_BROWSER, false) }
        var router by rememberStoredSetting(PlatformSettingsKeys.KEY_ROUTER_ADMIN_DEFAULT_BROWSER, settings::putBoolean) { settings.getBoolean(PlatformSettingsKeys.KEY_ROUTER_ADMIN_DEFAULT_BROWSER, false) }
        var qsb by rememberStoredSetting(PlatformSettingsKeys.KEY_QSB_DEFAULT_BROWSER, settings::putBoolean) { settings.getBoolean(PlatformSettingsKeys.KEY_QSB_DEFAULT_BROWSER, false) }
        AppSection(title = stringResource(R.string.default_browser_switches_title)) {
            SwitchPreference(
                checked = mishare,
                onCheckedChange = { mishare = it },
                title = stringResource(R.string.default_browser_mishare_title),
                summary = stringResource(R.string.default_browser_mishare_summary),
                startAction = { HostIcon(MISHARE) },
            )
            SwitchPreference(
                checked = taplus,
                onCheckedChange = { taplus = it },
                title = stringResource(R.string.default_browser_taplus_title),
                summary = stringResource(R.string.default_browser_taplus_summary),
                startAction = { HostIcon(TAPLUS) },
            )
            SwitchPreference(
                checked = xiaoaiScreen,
                onCheckedChange = { xiaoaiScreen = it },
                title = stringResource(R.string.default_browser_xiaoai_screen_title),
                summary = stringResource(R.string.default_browser_xiaoai_screen_summary),
                startAction = { HostIcon(VOICE_ASSIST) },
            )
            SwitchPreference(
                checked = xiaoaiRecommend,
                onCheckedChange = { xiaoaiRecommend = it },
                title = stringResource(R.string.default_browser_xiaoai_recommend_title),
                summary = stringResource(R.string.default_browser_xiaoai_recommend_summary),
                startAction = { HostIcon(VOICE_ASSIST) },
            )
            SwitchPreference(
                checked = copyDirect,
                onCheckedChange = { copyDirect = it },
                title = stringResource(R.string.tweaks_aicr_default_browser_title),
                summary = stringResource(R.string.tweaks_aicr_default_browser_summary),
                startAction = { HostIcon(AICR) },
            )
            SwitchPreference(
                checked = router,
                onCheckedChange = { router = it },
                title = stringResource(R.string.default_browser_router_title),
                summary = stringResource(R.string.default_browser_router_summary),
                startAction = { HostIcon(SETTINGS) },
            )
            SwitchPreference(
                checked = qsb,
                onCheckedChange = { qsb = it },
                title = stringResource(R.string.default_browser_qsb_title),
                summary = stringResource(R.string.default_browser_qsb_summary),
                startAction = { HostIcon(QSB) },
            )
        }
    }
}

@Composable
private fun CurrentDefaultBrowser() {
    val browser = rememberDefaultBrowser()
    val resolved = browser?.getOrNull()
    AppSection {
        BasicComponent(
            title = stringResource(R.string.default_browser_current_title),
            summary = when {
                browser == null -> null
                resolved == null -> stringResource(R.string.default_browser_current_none)
                else -> resolved.second
            },
            startAction = resolved?.let { (packageName, label) ->
                { ApplicationIcon(packageName, Modifier.padding(end = 6.dp), contentDescription = label) }
            },
        )
    }
}

/** Outer null while resolving; a success holding null when Android has no default browser. */
@Composable
internal fun rememberDefaultBrowser(): Result<Pair<String, String>?>? {
    val context = LocalContext.current
    val browser by produceState<Result<Pair<String, String>?>?>(initialValue = null) {
        value = Result.success(withContext(Dispatchers.IO) { defaultBrowser(context) })
    }
    return browser
}

@Composable
private fun HostIcon(packageName: String) {
    ApplicationIcon(packageName, Modifier.padding(end = 6.dp), contentDescription = packageName)
}

/** The package and label Android opens a web link with, or null while it would show a chooser. */
private fun defaultBrowser(context: Context): Pair<String, String>? = runCatching {
    val pm = context.packageManager
    val probe = Intent(Intent.ACTION_VIEW, "https://example.invalid/".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    val info = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return@runCatching null
    val packageName = info.packageName
    if (packageName == "android" || packageName == "com.android.intentresolver" ||
        info.name.contains("ResolverActivity", ignoreCase = true)
    ) return@runCatching null
    packageName to pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
}.getOrNull()
