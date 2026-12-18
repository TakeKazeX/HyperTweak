package com.takekazex.hypertweak.ui.page.systemui.controlcenter

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.IconSettingsKeys
import com.takekazex.hypertweak.settings.contract.PrivacyIndicatorPolicy
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.chrome.AppIcons
import com.takekazex.hypertweak.ui.chrome.AppLazyPage
import com.takekazex.hypertweak.ui.chrome.AppTextField
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import com.takekazex.hypertweak.ui.page.systemui.icon.decodeIconSettings
import java.text.Collator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val APP_ICON_PX = 96

private data class PrivacyAppEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
)

@Composable
fun PrivacyExcludedAppsPage(onBack: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    val context = LocalContext.current
    val initialSelected = remember {
        decodeIconSettings(settingsStore).controlCenter.privacyExcludedApps
    }
    var selected by remember { mutableStateOf(initialSelected) }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    val searchState = rememberTextFieldState()
    val iconCache = remember { LruCache<String, ImageBitmap>(128) }
    val apps by produceState<List<PrivacyAppEntry>?>(initialValue = null, context, initialSelected) {
        value = withContext(Dispatchers.IO) { loadPrivacyApps(context, initialSelected) }
    }

    val query = searchState.text.toString().trim()
    val filtered = remember(apps, showSystem, query, initialSelected) {
        val loaded = apps ?: return@remember null
        val collator = Collator.getInstance()
        loaded
            .asSequence()
            .filter { entry ->
                showSystem || !entry.isSystem || entry.packageName in initialSelected
            }
            .filter { entry ->
                query.isEmpty() ||
                    entry.label.contains(query, ignoreCase = true) ||
                    entry.packageName.contains(query, ignoreCase = true)
            }
            .sortedWith(
                compareByDescending<PrivacyAppEntry> { it.packageName in initialSelected }
                    .thenComparator { a, b -> collator.compare(a.label, b.label) }
                    .thenBy { it.packageName }
            )
            .toList()
    }

    fun updateSelection(packageName: String, excluded: Boolean) {
        val next = PrivacyIndicatorPolicy.normalizeExcludedApps(
            if (excluded) selected + packageName else selected - packageName
        )
        selected = next
        settingsStore.putStringSet(IconSettingsKeys.KEY_ICON_PRIVACY_EXCLUDED_APPS, next)
    }

    AppLazyPage(
        title = stringResource(R.string.privacy_indicator_excluded_apps),
        onBack = onBack,
        backContentDescription = stringResource(R.string.icon_back),
    ) {
        item(key = "hint") {
            Text(
                text = stringResource(R.string.privacy_indicator_excluded_apps_hint),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        item(key = "controls") {
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                AppTextField(
                    state = searchState,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    label = stringResource(R.string.privacy_indicator_excluded_apps_search),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    trailingIcon = if (searchState.text.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchState.clearText() }) {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = stringResource(R.string.privacy_indicator_excluded_apps_clear_search),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                )
                            }
                        }
                    } else null,
                )
                SwitchPreference(
                    checked = showSystem,
                    onCheckedChange = { showSystem = it },
                    title = stringResource(R.string.privacy_indicator_excluded_apps_show_system),
                )
            }
        }
        item(key = "gap") { Spacer(Modifier.height(6.dp)) }
        when {
            filtered == null -> item(key = "loading") {
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Text(
                        text = stringResource(R.string.privacy_indicator_excluded_apps_loading),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            filtered.isEmpty() -> item(key = "empty") {
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Text(
                        text = stringResource(R.string.privacy_indicator_excluded_apps_empty),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            else -> items(filtered, key = { it.packageName }) { entry ->
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
                    SwitchPreference(
                        checked = entry.packageName in selected,
                        onCheckedChange = { updateSelection(entry.packageName, it) },
                        title = entry.label,
                        summary = entry.packageName,
                        startAction = { AppRowIcon(context, entry.packageName, iconCache) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppRowIcon(
    context: Context,
    packageName: String,
    cache: LruCache<String, ImageBitmap>,
) {
    val cached = cache.get(packageName)
    val icon by produceState(initialValue = cached, packageName) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val bitmap = context.packageManager.getApplicationIcon(packageName)
                        .toBitmap(APP_ICON_PX, APP_ICON_PX)
                        .asImageBitmap()
                    cache.put(packageName, bitmap)
                    bitmap
                }.getOrNull()
            }
        }
    }
    if (icon != null) {
        Image(
            bitmap = icon!!,
            contentDescription = null,
            modifier = Modifier.padding(end = 12.dp).size(36.dp),
        )
    } else {
        Spacer(Modifier.padding(end = 12.dp).size(36.dp))
    }
}

private fun loadPrivacyApps(context: Context, saved: Set<String>): List<PrivacyAppEntry> {
    val pm = context.packageManager
    val entries = LinkedHashMap<String, PrivacyAppEntry>()
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    runCatching { pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL) }
        .getOrDefault(emptyList())
        .forEach { info ->
            val appInfo = info.activityInfo?.applicationInfo ?: return@forEach
            val pkg = appInfo.packageName ?: return@forEach
            if (pkg !in entries) {
                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
                entries[pkg] = PrivacyAppEntry(
                    packageName = pkg,
                    label = label.ifBlank { pkg },
                    isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                )
            }
        }
    runCatching { pm.getInstalledApplications(0) }
        .getOrDefault(emptyList())
        .forEach { appInfo ->
            val pkg = appInfo.packageName ?: return@forEach
            if (pkg !in entries) {
                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
                entries[pkg] = PrivacyAppEntry(
                    packageName = pkg,
                    label = label.ifBlank { pkg },
                    isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                )
            }
        }
    saved.forEach { pkg ->
        if (pkg !in entries) {
            entries[pkg] = PrivacyAppEntry(packageName = pkg, label = pkg, isSystem = false)
        }
    }
    return entries.values.toList()
}
