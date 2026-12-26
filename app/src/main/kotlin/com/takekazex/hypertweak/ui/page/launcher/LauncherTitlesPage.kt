package com.takekazex.hypertweak.ui.page.launcher

import android.content.Intent
import android.util.LruCache
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.LauncherTitles
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppLazyPage
import com.takekazex.hypertweak.ui.chrome.AppOverlayDialog
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.AppTextButton
import com.takekazex.hypertweak.ui.chrome.AppTextField
import com.takekazex.hypertweak.ui.chrome.ArrowPreference
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import com.takekazex.hypertweak.ui.components.AppRowIcon
import java.text.Collator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun LauncherEntryPreferences(onTitles: () -> Unit) {
    val context = LocalContext.current
    val store = LocalAppSettingsStore.current
    var expanded by rememberStoredSetting(PlatformSettingsKeys.KEY_LAUNCHER_SHORTCUT_MANAGEMENT, store::putBoolean) {
        store.getBoolean(PlatformSettingsKeys.KEY_LAUNCHER_SHORTCUT_MANAGEMENT, false)
    }
    AppSection(title = stringResource(R.string.desktop_entries)) {
        SwitchPreference(
            checked = expanded, onCheckedChange = { expanded = it },
            title = stringResource(R.string.desktop_shortcut_unlock),
            summary = stringResource(R.string.desktop_shortcut_unlock_summary),
        )
        ArrowPreference(title = stringResource(R.string.desktop_shortcut_management), onClick = {
            val intent = Intent("com.miui.home.settings.action.ALL_HIDE_APP_SETTINGS").setPackage("com.miui.home")
            runCatching { context.startActivity(intent) }.onFailure {
                Toast.makeText(context, R.string.desktop_shortcut_unavailable, Toast.LENGTH_SHORT).show()
            }
        })
        ArrowPreference(title = stringResource(R.string.desktop_titles),
            summary = stringResource(R.string.desktop_titles_summary), onClick = onTitles)
    }
}

private data class LauncherEntry(val component: String, val label: String, val multiple: Boolean)

@Composable
internal fun LauncherTitlesPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = LocalAppSettingsStore.current
    var raw by rememberStoredSetting(PlatformSettingsKeys.KEY_LAUNCHER_TITLES, store::putString) {
        store.getString(PlatformSettingsKeys.KEY_LAUNCHER_TITLES, "")
    }
    val titles = remember(raw) { LauncherTitles.decode(raw).orEmpty() }
    val initial = remember { titles.keys }
    val icons = remember { LruCache<String, ImageBitmap>(128) }
    val search = rememberTextFieldState()
    val input = rememberTextFieldState()
    // The component outlives the dialog's visibility so its exit animation keeps the title.
    var component by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val entries by produceState<List<LauncherEntry>?>(null, context) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val labels = pm.queryIntentActivities(intent, 0).associate {
                it.activityInfo.packageName + "/" + it.activityInfo.name to it.loadLabel(pm).toString()
            }
            val counts = labels.keys.groupingBy { it.substringBefore('/') }.eachCount()
            val collator = Collator.getInstance()
            (labels.keys + initial).map { component ->
                LauncherEntry(component, labels[component] ?: component.substringBefore('/'),
                    counts[component.substringBefore('/')] != 1)
            }.sortedWith(compareByDescending<LauncherEntry> { it.component in initial }
                .thenComparator { a, b -> collator.compare(a.label, b.label) }.thenBy { it.component })
        }
    }
    val query = search.text.toString().trim()
    val visible = remember(entries, query, titles) {
        entries?.filter { it.label.contains(query, true) || it.component.contains(query, true) ||
            titles[it.component].orEmpty().contains(query, true) }
    }
    AppLazyPage(title = stringResource(R.string.desktop_titles), onBack = onBack,
        backContentDescription = stringResource(R.string.icon_back),
        dialogs = {
            component?.let { target ->
                LauncherTitleDialog(show = editing, component = target,
                    label = entries?.find { it.component == target }?.label ?: target,
                    input = input, raw = raw, titles = titles,
                    onDismiss = { editing = false },
                    onConfirm = { raw = it; editing = false })
            }
        }) {
        item {
            Text(stringResource(R.string.desktop_titles_hint), modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            AppTextField(state = search, label = stringResource(R.string.app_selection_search),
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp))
        }
        if (visible.isNullOrEmpty()) item {
            Text(stringResource(if (visible == null) R.string.app_selection_loading else R.string.app_selection_empty),
                modifier = Modifier.padding(16.dp))
        } else items(visible, key = { it.component }) { entry ->
            val pkg = entry.component.substringBefore('/')
            val alias = titles[entry.component]
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
                ArrowPreference(title = alias ?: entry.label,
                    summary = listOfNotNull(if (alias != null) entry.label else null,
                        if (entry.multiple) entry.component else pkg).joinToString(" · "),
                    startAction = { AppRowIcon(context, pkg, icons) },
                    onClick = {
                        input.setTextAndPlaceCursorAtEnd(alias.orEmpty())
                        component = entry.component
                        editing = true
                    })
            }
        }
    }
}

@Composable
private fun LauncherTitleDialog(
    show: Boolean,
    component: String,
    label: String,
    input: TextFieldState,
    raw: String,
    titles: Map<String, String>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val title = input.text.toString().trim()
    val next = LauncherTitles.encode(if (title.isEmpty()) titles - component else titles + (component to title))
    val fits = next.length <= LauncherTitles.MAX_UNITS
    AppOverlayDialog(show = show, title = label,
        summary = stringResource(if (fits) R.string.desktop_titles_edit else R.string.desktop_titles_full),
        onDismissRequest = onDismiss, content = {
            AppTextField(state = input, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                lineLimits = TextFieldLineLimits.SingleLine,
                inputTransformation = InputTransformation.byValue { previous, proposed ->
                    if (proposed.length <= LauncherTitles.MAX_TITLE && proposed.none(Char::isISOControl)) proposed else previous
                })
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AppTextButton(text = stringResource(R.string.scale_cancel), modifier = Modifier.weight(1f),
                    onClick = onDismiss)
                AppTextButton(text = stringResource(R.string.scale_ok), modifier = Modifier.weight(1f),
                    enabled = fits && next != raw, colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = { onConfirm(next) })
            }
        })
}
