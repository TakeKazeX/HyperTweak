package com.takekazex.hypertweak.ui.page.systemui.icon

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.settings.contract.IconSlotPolicy
import com.takekazex.hypertweak.settings.contract.IconSlotPolicyConfig
import com.takekazex.hypertweak.settings.contract.IconTunerContract
import com.takekazex.hypertweak.ui.app.LocalAppSettingsStore
import com.takekazex.hypertweak.ui.app.rememberStoredSetting
import com.takekazex.hypertweak.ui.chrome.AppDropdownPreference as OverlayDropdownPreference
import com.takekazex.hypertweak.ui.chrome.AppPage
import com.takekazex.hypertweak.ui.chrome.AppSection
import com.takekazex.hypertweak.ui.chrome.AppTextButton as TextButton
import com.takekazex.hypertweak.ui.chrome.appPageScroll
import com.takekazex.hypertweak.ui.components.DragReorderColumn
import com.takekazex.hypertweak.ui.components.DragReorderViewport
import com.takekazex.hypertweak.ui.components.MiuixExpandableContent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Sort
import com.takekazex.hypertweak.ui.chrome.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Uniform row height: [DragReorderColumn] converts a pixel offset into an index with it. */
private val ORDER_ROW_HEIGHT = 56.dp

/**
 * Order editor behind the icon tuner's 图标顺序 row.
 *
 * The Layout tab used to ask for the custom order as a comma-separated list of host-slot wire names
 * (`stacked_mobile_icon`, …), which gave no feedback about what was being ordered. This page
 * replaces it with the same [IconSlotCatalog] rows the 其他图标 tab renders — Material preview icon
 * plus localized name — as a drag list written back through [IconSlotPolicy.orderEntries], the exact
 * wire format the host hook already reads. The drag list is [IconSlotCatalog.orderSlots], the host's
 * own slot order, so before the first drag it shows the order SystemUI is already using.
 *
 * Hiding an icon deliberately stays on the 其他图标 tab: its `icon_tuner_slot_*` mode is a superset
 * of the legacy `icon_ext_blocked` list (HIDE_EVERYWHERE *is* "extra hidden"), without that key's
 * precedence over the mode, so there is no second hiding control here.
 *
 * Edits refresh existing SystemUI icon groups through the remote settings listener.
 * This page keeps no preference cache, so values are re-read on the next visit.
 */
@Composable
fun IconOrderPage(onBack: () -> Unit) {
    val settingsStore = LocalAppSettingsStore.current
    val scrollBehavior = MiuixScrollBehavior()
    val pageScroll = rememberScrollState()

    // The auto-scroll threshold is compared against the scroll viewport's own bounds, so a
    // platform inset or a large-font top bar cannot move the effective edge.
    val viewport = remember { DragReorderViewport() }

    val config = decodeIconSettings(settingsStore)
    val storedEntries = remember {
        (config.value(IconTunerContract.KEY_POSITION_VALUES) as? Set<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()
    }
    val offCatalogEntries = remember(storedEntries) {
        IconSlotPolicy.parseLegacyOrder(storedEntries)
            .filterNot { it.slot in IconSlotCatalog.orderSlots }
            .mapTo(linkedSetOf()) { "${it.index}:${it.slot}" }
    }

    var position by rememberStoredSetting(IconTunerContract.KEY_POSITION, settingsStore::putInt) { config.value(IconTunerContract.KEY_POSITION) as? Int ?: IconSlotPolicyConfig.POSITION_SYSTEM }
    var reorderHidden by rememberStoredSetting(IconTunerContract.KEY_POSITION_REORDER, settingsStore::putBoolean) { config.value(IconTunerContract.KEY_POSITION_REORDER) as? Boolean ?: false }
    var order by rememberSaveable { mutableStateOf(IconSlotPolicy.displayOrder(storedEntries, IconSlotCatalog.orderSlots)) }

    /** Stores the displayed order plus the carry-over entries the list cannot show. */
    fun persistOrder(slots: List<String>) {
        settingsStore.putStringSet(IconTunerContract.KEY_POSITION_VALUES, IconSlotPolicy.editedOrderEntries(slots, storedEntries))
    }

    fun writeOrder(slots: List<String>) {
        order = slots
        persistOrder(slots)
    }

    val positions = listOf(
        stringResource(R.string.icon_position_system),
        stringResource(R.string.icon_position_wifi_before_mobile),
        stringResource(R.string.icon_position_custom),
        stringResource(R.string.icon_position_mobile_before_wifi)
    )
    val custom = position == IconSlotPolicyConfig.POSITION_CUSTOM

    AppPage(
        title = stringResource(R.string.icon_position_title),
        onBack = onBack,
        backContentDescription = stringResource(R.string.icon_back),
        scrollBehavior = scrollBehavior,
    ) { padding ->
        // The measurement has to sit outside the scroll modifier: coordinates reported from inside
        // a scrolling container move with the content instead of describing the viewport.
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

                AppSection(title = stringResource(R.string.icon_order_mode_title)) {
                    OverlayDropdownPreference(
                        title = stringResource(R.string.icon_order_mode_title),
                        summary = stringResource(R.string.icon_position_summary),
                        items = positions,
                        selectedIndex = position.coerceIn(0, positions.lastIndex),
                        onSelectedIndexChange = { index ->
                            position = index
                        }
                    )
                    SwitchPreference(
                        checked = reorderHidden,
                        onCheckedChange = { checked ->
                            reorderHidden = checked
                        },
                        title = stringResource(R.string.icon_position_reorder_hidden),
                        summary = stringResource(R.string.icon_position_reorder_hidden_summary)
                    )
                    // Hiding itself stays on the 其他图标 tab, where the per-slot mode dropdown
                    // already offers 隐藏; say so instead of leaving a dead end here.
                    OrderHint(stringResource(R.string.icon_order_hide_pointer))
                }

                MiuixExpandableContent(visible = custom) {
                    AppSection(title = stringResource(R.string.icon_position_custom)) {
                        OrderHint(stringResource(R.string.icon_order_custom_hint))
                        DragReorderColumn(
                            items = order,
                            key = { it },
                            scrollState = pageScroll,
                            viewport = viewport,
                            onReorder = { writeOrder(it) },
                            rowHeight = ORDER_ROW_HEIGHT,
                        ) { slot -> SlotOrderRow(slot) }
                        TextButton(
                            text = stringResource(R.string.icon_order_custom_reset),
                            onClick = {
                                // Reset re-writes the stored set from the carry-over entries
                                // only: an empty set is the stored form of "system order".
                                order = IconSlotCatalog.orderSlots
                                settingsStore.putStringSet(IconTunerContract.KEY_POSITION_VALUES, offCatalogEntries)
                            },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        )
                    }
                }

                Spacer(Modifier.height(padding.calculateBottomPadding() + 24.dp))
            }
        }
    }
}

@Composable
private fun OrderHint(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

/** One drag row: Material preview icon, localized name and the drag handle. */
@Composable
private fun SlotOrderRow(slot: String) {
    val info = IconSlotCatalog.of(slot)
    Row(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SlotRowGlyph(
            iconRes = info?.iconRes ?: IconSlotCatalog.fallbackIconRes(),
            tint = MiuixTheme.colorScheme.onSurfaceVariantActions
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = if (info != null) {
                stringResource(info.labelRes)
            } else {
                IconSlotCatalog.fallbackLabel(slot)
            },
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = MiuixIcons.Sort,
            contentDescription = stringResource(R.string.icon_order_drag_handle),
            modifier = Modifier.size(20.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantActions
        )
    }
}
