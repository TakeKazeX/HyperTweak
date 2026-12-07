package com.takekazex.hypertweak.ui.page.platform

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys
import com.takekazex.hypertweak.settings.contract.ShareMenuLists
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.chrome.AppPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.appPageScroll
import com.takekazex.hypertweak.ui.components.DragReorderColumn
import com.takekazex.hypertweak.ui.components.DragReorderViewport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Pin
import top.yukonga.miuix.kmp.icon.extended.Sort
import top.yukonga.miuix.kmp.icon.extended.Unpin
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Which system menu the editor edits; each keeps its own [ShareMenuLists] keys. */
enum class ShareMenuKind(val hiddenKey: String, val pinnedKey: String) {
    Share(PlatformSettingsKeys.KEY_SHARE_MENU_HIDDEN, PlatformSettingsKeys.KEY_SHARE_MENU_PINNED),
    OpenWith(PlatformSettingsKeys.KEY_OPEN_WITH_HIDDEN, PlatformSettingsKeys.KEY_OPEN_WITH_PINNED),
}

/** One resolved activity the menu can list. [key] is the flattened component the hooks compare. */
private class MenuEntry(val key: String, val appLabel: String, val label: String, val icon: ImageBitmap?)

private val ENTRY_ROW_HEIGHT = 64.dp
private const val ICON_PX = 96

/**
 * Editor behind 分享面板 → 编辑分享菜单 / 编辑打开方式. Every entry the system menu could list is a
 * switch row (on = shown) with a pin button; pinned entries form a drag list at the top, in the
 * order they appear first in the menu. Stored entries that are not installed now stay stored, so
 * reinstalling an app restores its choice. Changes apply the next time the menu opens.
 */
@Composable
fun ShareMenuEditorPage(kind: ShareMenuKind, onBack: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    val pageScroll = rememberScrollState()
    val viewport = remember { DragReorderViewport() }

    var hidden by remember { mutableStateOf(ShareMenuLists.decode(settingsStore.getString(kind.hiddenKey, "")).toSet()) }
    var pinned by remember { mutableStateOf(ShareMenuLists.decode(settingsStore.getString(kind.pinnedKey, ""))) }
    var hideRecommend by remember {
        mutableStateOf(settingsStore.getBoolean(PlatformSettingsKeys.KEY_OPEN_WITH_HIDE_RECOMMEND, false))
    }
    val entries by produceState<List<MenuEntry>?>(initialValue = null, kind) {
        value = withContext(Dispatchers.IO) { loadEntries(context, kind) }
    }

    fun writeHidden(value: Set<String>) {
        hidden = value
        settingsStore.putString(kind.hiddenKey, ShareMenuLists.encode(value.sorted()))
    }
    fun writePinned(value: List<String>) {
        pinned = value
        settingsStore.putString(kind.pinnedKey, ShareMenuLists.encode(value))
    }

    AppPage(
        title = stringResource(if (kind == ShareMenuKind.Share) R.string.share_menu_editor_title else R.string.open_with_editor_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.icon_back),
        scrollBehavior = scrollBehavior,
    ) { padding ->
        Box(
            Modifier.fillMaxSize().onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInRoot()
                viewport.top = bounds.top
                viewport.bottom = bounds.bottom
            }
        ) {
            Column(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .appPageScroll(scrollBehavior)
                    .verticalScroll(pageScroll, overscrollEffect = null)
            ) {
                Spacer(Modifier.height(padding.calculateTopPadding() + 8.dp))
                EditorHint(stringResource(R.string.share_menu_editor_hint))

                if (kind == ShareMenuKind.OpenWith) {
                    AppSection {
                        SwitchPreference(
                            checked = hideRecommend,
                            onCheckedChange = {
                                hideRecommend = it
                                settingsStore.putBoolean(PlatformSettingsKeys.KEY_OPEN_WITH_HIDE_RECOMMEND, it)
                            },
                            title = stringResource(R.string.open_with_hide_recommend),
                            summary = stringResource(R.string.open_with_hide_recommend_summary),
                        )
                    }
                }

                val loaded = entries
                val byKey = remember(loaded) { loaded.orEmpty().associateBy { it.key } }
                if (pinned.isNotEmpty()) {
                    AppSection(title = stringResource(R.string.share_menu_pinned_title)) {
                        EditorHint(stringResource(R.string.share_menu_pinned_hint))
                        DragReorderColumn(
                            items = pinned,
                            key = { it },
                            scrollState = pageScroll,
                            viewport = viewport,
                            onReorder = ::writePinned,
                            // Rows share one height for the drag math; grow it with the font scale
                            // so the two-line label still fits at large font sizes.
                            rowHeight = ENTRY_ROW_HEIGHT * LocalDensity.current.fontScale.coerceAtLeast(1f),
                        ) { key ->
                            PinnedRow(byKey[key], key, onUnpin = { writePinned(pinned - key) })
                        }
                    }
                }

                AppSection(title = stringResource(R.string.share_menu_entries_title)) {
                    when {
                        loaded == null -> EditorHint(stringResource(R.string.share_menu_loading))
                        loaded.isEmpty() -> EditorHint(stringResource(R.string.share_menu_empty))
                        else -> loaded.forEach { entry ->
                            val shown = entry.key !in hidden
                            val isPinned = entry.key in pinned
                            SwitchPreference(
                                checked = shown,
                                onCheckedChange = { show ->
                                    if (show) {
                                        writeHidden(hidden - entry.key)
                                    } else {
                                        // A hidden entry never shows, so it cannot stay pinned either.
                                        writeHidden(hidden + entry.key)
                                        if (isPinned) writePinned(pinned - entry.key)
                                    }
                                },
                                title = entry.appLabel,
                                summary = entry.label.takeIf { it != entry.appLabel },
                                startAction = { EntryIcon(entry.icon) },
                                endActions = {
                                    IconButton(
                                        onClick = {
                                            writePinned(if (isPinned) pinned - entry.key else pinned + entry.key)
                                        },
                                        enabled = shown,
                                    ) {
                                        Icon(
                                            imageVector = if (isPinned) MiuixIcons.Unpin else MiuixIcons.Pin,
                                            contentDescription = stringResource(
                                                if (isPinned) R.string.share_menu_unpin else R.string.share_menu_pin
                                            ),
                                            tint = if (isPinned) MiuixTheme.colorScheme.primary
                                            else MiuixTheme.colorScheme.onSurfaceVariantActions,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(padding.calculateBottomPadding() + 24.dp))
            }
        }
    }
}

@Composable
private fun EditorHint(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun EntryIcon(icon: ImageBitmap?) {
    if (icon != null) {
        Image(bitmap = icon, contentDescription = null, modifier = Modifier.padding(end = 12.dp).size(36.dp))
    } else {
        Spacer(Modifier.padding(end = 12.dp).size(36.dp))
    }
}

/** A drag row; an entry that is not installed now shows its stored component so it can be unpinned. */
@Composable
private fun PinnedRow(entry: MenuEntry?, key: String, onUnpin: () -> Unit) {
    Row(
        Modifier.fillMaxSize().padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EntryIcon(entry?.icon)
        Column(Modifier.weight(1f)) {
            Text(text = entry?.appLabel ?: key, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = entry?.label?.takeIf { it != entry.appLabel }
            if (detail != null) {
                Text(
                    text = detail,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onUnpin) {
            Icon(
                imageVector = MiuixIcons.Unpin,
                contentDescription = stringResource(R.string.share_menu_unpin),
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = MiuixIcons.Sort,
            contentDescription = stringResource(R.string.icon_order_drag_handle),
            modifier = Modifier.size(20.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
        )
    }
}

/**
 * Activities the menu can list, from the same intent shapes the menus resolve: SEND /
 * SEND_MULTIPLE for the share menu and VIEW on content/file URIs for Open with. Only default-category
 * activities are listed, as the resolver itself requires. Sorted by app, then entry label.
 */
private fun loadEntries(context: Context, kind: ShareMenuKind): List<MenuEntry> {
    val pm = context.packageManager
    val intents = when (kind) {
        ShareMenuKind.Share -> listOf("*/*", "text/plain", "image/*", "video/*").map {
            Intent(Intent.ACTION_SEND).setType(it)
        } + Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
        ShareMenuKind.OpenWith -> listOf("content://media/item", "file:///sdcard/item").map {
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(it), "*/*")
        }
    }
    val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
    val resolved = linkedMapOf<String, android.content.pm.ResolveInfo>()
    intents.forEach { intent ->
        runCatching { pm.queryIntentActivities(intent, flags) }.getOrDefault(emptyList()).forEach { info ->
            val activity = info.activityInfo ?: return@forEach
            if (activity.packageName == context.packageName) return@forEach
            resolved.putIfAbsent("${activity.packageName}/${activity.name}", info)
        }
    }
    return resolved.map { (key, info) ->
        val appLabel = runCatching { info.activityInfo.applicationInfo.loadLabel(pm).toString() }.getOrDefault(info.activityInfo.packageName)
        val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(appLabel)
        val icon = runCatching { info.loadIcon(pm).toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull()
        MenuEntry(key, appLabel, label, icon)
    }.sortedWith(compareBy(java.text.Collator.getInstance(), MenuEntry::appLabel).thenBy(java.text.Collator.getInstance(), MenuEntry::label))
}
