package com.takekazex.hypertweak.ui.page.systemui.icon

import com.takekazex.hypertweak.settings.contract.IconSettingsPreferencePolicy
import com.takekazex.hypertweak.settings.contract.IconSlotPolicy
import com.takekazex.hypertweak.settings.contract.IconSlotPolicyConfig
import com.takekazex.hypertweak.presentation.icon.Claim
import com.takekazex.hypertweak.presentation.icon.RendererId
import com.takekazex.hypertweak.presentation.icon.IconLayoutPlan
import com.takekazex.hypertweak.presentation.icon.NetworkDisplayModel
import com.takekazex.hypertweak.presentation.icon.PlanSurface
import com.takekazex.hypertweak.presentation.icon.SlotPart
import com.takekazex.hypertweak.presentation.icon.Ownership
import com.takekazex.hypertweak.settings.contract.SignalStyle
import com.takekazex.hypertweak.presentation.icon.MobileSignalEvent
import com.takekazex.hypertweak.presentation.icon.MobileSignalState
import com.takekazex.hypertweak.presentation.icon.NetworkIconVisibility
import com.takekazex.hypertweak.presentation.icon.duo.DuoBattery
import com.takekazex.hypertweak.presentation.icon.duo.DuoContent
import com.takekazex.hypertweak.presentation.icon.duo.DuoLayout
import com.takekazex.hypertweak.presentation.icon.duo.DuoPolicy
import com.takekazex.hypertweak.presentation.icon.duo.DuoSignalRow
import com.takekazex.hypertweak.settings.contract.IconSurface

/**
 * Pseudo-slot the preview draws with the production Duo glyph. It is never a host slot name.
 */
internal const val PREVIEW_DUO_SLOT = "duo"
internal const val PREVIEW_NATIVE_TYPE_SLOT = "preview_native_type"

/** Native per-subscription mobile slots: the ROM binds one of these per active SIM. */
internal const val SLOT_SINGLE_SIM1 = "preview_sim1"
internal const val SLOT_SINGLE_SIM2 = "preview_sim2"

/** The module's replacement slot for the stacked dual-row signal. */
private const val SLOT_STACKED = IconSlotPolicy.SLOT_STACKED_SIGNAL

/** Host slot every native per-subscription mobile holder is published under. */
private const val SLOT_WIFI = "wifi"
private const val SLOT_BATTERY = "handle_battery"

/**
 * Indicator sample drawn in the right cluster, before the pinned connectivity cluster.
 *
 * The host never reports which status-bar icons are actually showing to the settings process, so
 * the preview cannot be exhaustive. This is a deliberately short list: a mock that drew every slot
 * the module can reorder read as a wall of glyphs instead of a status bar. Reordering and hiding
 * still have visible feedback for these slots, and the layout/left-placement tabs move whatever
 * the user moved.
 */
internal val PREVIEW_INDICATOR_SLOTS: List<String> =
    listOf("alarm_clock", "bluetooth", "location", "zen")

/**
 * Most indicators the preview draws, so the sample above stays a sample even when more entries are
 * added later.
 */
internal const val PREVIEW_MAX_INDICATOR_SLOTS = 3

/**
 * Most left-placed icons the preview draws.
 *
 * The left container is the one region a user can fill with a dozen glyphs, and a preview that
 * mirrors all of them stops reading as a status bar. Only the first entries of the configured
 * order are drawn; a left-placed slot beyond this cap is deliberately absent rather than moved
 * back into the right cluster (the hook hides it there).
 */
internal const val PREVIEW_MAX_LEFT_SLOTS = 2

/**
 * Immutable rendering plan for one composition of the preview status bar.
 *
 * [leftSlots] draw immediately after the clock (the left container is inserted right after the
 * clock in SystemUI). [indicatorSlots] are the remaining right-cluster icons, right-aligned against
 * [coreSlots]; [coreSlots] are pinned to the end of the bar, with the battery last because the ROM
 * draws it in its own trailing container (`MiuiStatusBatteryContainer`).
 */
internal data class StatusBarPreviewModel(
    val leftSlots: List<String>,
    val indicatorSlots: List<String>,
    val coreSlots: List<String>,
    /** Duo glyph height in dp, already clamped to the same range the hook uses. */
    val duoSizeDp: Float,
    /** Space before the Duo icon in dp; negative pulls neighbouring icons closer. */
    val duoMarginStartDp: Float = com.takekazex.hypertweak.settings.contract.DuoSpacing.DEFAULT_MARGIN_START_DP,
    val duoContent: DuoContent? = null,
    val small5GaEnabled: Boolean = false,
    val typography: com.takekazex.hypertweak.settings.contract.MobileTypeTypography = com.takekazex.hypertweak.settings.contract.MobileTypeTypography()
) {
    val showNetworkType: Boolean
        get() = PREVIEW_NATIVE_TYPE_SLOT in coreSlots
}

/** Raw settings the preview reasons about; all values come from the page's live preference state. */
internal data class StatusBarPreviewInput(
    val position: Int,
    val customOrder: Set<String>,
    val reorderHidden: Boolean,
    val slotModes: Map<String, Int>,
    val extraHidden: Set<String>,
    val leftSlots: Set<String>,
    val stackedEnabled: Boolean,
    val duoEnabled: Boolean,
    val duoSizeDp: Float,
    val duoMarginStartDp: Float = com.takekazex.hypertweak.settings.contract.DuoSpacing.DEFAULT_MARGIN_START_DP,
    val hideMobileOnWifi: Boolean,
    val hideWifiConnected: Boolean,
    val useSeparateCellularType: Boolean,
    val typeOrder: Int = 0,
    val keepCellularTypeOnWifi: Boolean = false,
    val hideNonDefaultSim: Boolean = false,
    val hideSimOne: Boolean = false,
    val hideSimTwo: Boolean = false,
    val small5GaEnabled: Boolean = false,
    val rotationLockEnabled: Boolean = false,
    val typography: com.takekazex.hypertweak.settings.contract.MobileTypeTypography = com.takekazex.hypertweak.settings.contract.MobileTypeTypography()
)

/**
 * Applies the icon-tuner policy to the preview sample. Pure so the layout rules are unit-tested
 * instead of only being visible on a device.
 *
 * The sample represents a WiFi-connected dual-SIM phone, which is why [StatusBarPreviewInput.
 * hideMobileOnWifi] removes the signal group and [StatusBarPreviewInput.hideWifiConnected] removes
 * the WiFi slot.
 */
internal fun buildStatusBarPreview(input: StatusBarPreviewInput): StatusBarPreviewModel {
    val modes = IconSlotPolicy.foldExtraHiddenIntoModes(input.slotModes, input.extraHidden)
    val config = IconSlotPolicyConfig(
        position = input.position,
        customOrderEntries = input.customOrder,
        reorderHidden = input.reorderHidden,
        slotModes = modes,
        enabledModuleSlots = if (input.stackedEnabled) IconSlotPolicy.STACKED_SLOTS.toSet() else emptySet(),
        leftSlots = input.leftSlots,
        stackedTypeLeading = IconSettingsPreferencePolicy.stackedTypeLeading(input.typeOrder)
    )
    val visibility = NetworkIconVisibility(
        hideMobileOnWifi = input.hideMobileOnWifi,
        hideWifi = input.hideWifiConnected,
        hideNonDefaultSim = input.hideNonDefaultSim,
        hideSimOne = input.hideSimOne,
        hideSimTwo = input.hideSimTwo,
        slotModes = modes
    )
    val network = NetworkDisplayModel(previewMobileState, wifiDefault = true, wifiConnected = true,
        slotOf = { it - 1 }, visibility = visibility)
    val style = when { input.duoEnabled -> SignalStyle.DUO; input.stackedEnabled -> SignalStyle.STACKED; else -> SignalStyle.NORMAL }
    val owner = if (style == SignalStyle.DUO) RendererId.DUO else RendererId.STACKED
    val claims = if (style == SignalStyle.NORMAL) emptyList() else listOf(
        Claim(owner, PlanSurface.STATUS_BAR,
            previewMobileState.subscriptionOrder.mapTo(mutableSetOf<SlotPart>()) { SlotPart.MobileBars(it) },
            ready = true, priority = 0)
    )
    val layout = IconLayoutPlan.plan(config, style, network, claims, IconSlotCatalog.slots)[PlanSurface.STATUS_BAR]
    val order = layout.order
    val hostIndex = { slot: String ->
        order.indexOf(slot).let { if (it < 0) Int.MAX_VALUE else it }
    }

    val rotation = IconSlotPolicy.SLOT_ROTATION_LOCK
    val showRotation = input.rotationLockEnabled && IconSlotPolicy.rotationLockShowsOnStatusBar(
        IconSlotPolicy.modeFor(rotation, modes), rotation in input.leftSlots
    )
    val left = leftPreviewSlots(layout.leftSlots)
        .filter { it != rotation || showRotation }
        .sortedWith(compareBy({ it == IconSlotPolicy.SLOT_NETWORK_SPEED }, hostIndex))
        .take(PREVIEW_MAX_LEFT_SLOTS)
    val indicatorSample = if (showRotation) PREVIEW_INDICATOR_SLOTS + rotation else PREVIEW_INDICATOR_SLOTS
    val indicators = indicatorSample
        .filterNot { it in input.leftSlots }
        .filterNot { layout.owner(SlotPart.Slot(it)) is Ownership.Hidden }
        .sortedBy(hostIndex)
        .take(PREVIEW_MAX_INDICATOR_SLOTS)
    val hidden = previewMobileState.subscriptionOrder.filterTo(mutableSetOf()) {
        layout.owner(SlotPart.MobileRow(it)) is Ownership.Hidden
    }
    val hideWifi = layout.owner(SlotPart.Slot(SLOT_WIFI)) is Ownership.Hidden
    val replacementReady = previewMobileState.subscriptionOrder.any {
        layout.owner(SlotPart.MobileBars(it)) is Ownership.Replaced
    }
    val signal = signalPreviewSlots(input, config, hidden, replacementReady)
    val showType = 1 !in hidden && signal.isNotEmpty() && !input.duoEnabled
    val core = buildList {
        addAll(signal)
        // Stacked bars keep the native standalone label in the `mobile` slot; the host-order sort
        // below puts it on the side the slot policy anchored the bars to.
        if (showType && (input.useSeparateCellularType || input.stackedEnabled) && input.keepCellularTypeOnWifi) {
            val index = when (if (input.stackedEnabled) 0 else input.typeOrder) {
                1 -> signal.indexOf(SLOT_SINGLE_SIM1).let { if (it < 0) 0 else it + 1 }
                2 -> size
                else -> 0
            }
            add(index, PREVIEW_NATIVE_TYPE_SLOT)
        }
        // Duo folds the battery arc, the network state and the data card into one glyph, so its
        // glyph replaces the whole pinned cluster instead of joining it.
        if (!input.duoEnabled) {
            if (!hideWifi) add(SLOT_WIFI)
            // The order policy may front Wi-Fi; the battery never moves, because the host draws it
            // in a separate trailing container rather than in the icon row.
            sortBy { slot ->
                val hostSlot = when (slot) {
                    SLOT_SINGLE_SIM1, SLOT_SINGLE_SIM2 -> if (input.stackedEnabled) SLOT_STACKED else IconSlotPolicy.SLOT_MOBILE
                    PREVIEW_NATIVE_TYPE_SLOT -> IconSlotPolicy.SLOT_MOBILE
                    else -> slot
                }
                hostIndex(hostSlot)
            }
            if (!previewHidden(SLOT_BATTERY, config)) add(SLOT_BATTERY)
        }
    }

    return StatusBarPreviewModel(
        leftSlots = left,
        indicatorSlots = indicators,
        coreSlots = core,
        duoSizeDp = DuoLayout.safeSizeDp(input.duoSizeDp),
        duoMarginStartDp = com.takekazex.hypertweak.settings.contract.DuoSpacing.marginStart(input.duoMarginStartDp),
        duoContent = if (input.duoEnabled) {
            DuoPolicy.applyVisibility(previewDuoContent, hidden, hideWifi = hideWifi)
                .copy(typography = input.typography)
        } else null,
        small5GaEnabled = input.small5GaEnabled,
        typography = input.typography
    )
}

/**
 * The signal group for the selected display mode.
 *
 * Native is the ROM's own layout: one mobile holder per subscription, so a dual-SIM bar shows both
 * cards' badged signal icons. Stacked replaces the pair with the module's two-row glyph, and Duo
 * folds signal, WiFi and battery into one glyph.
 */
private val previewMobileState = MobileSignalState()
    .reduce(MobileSignalEvent.Subscriptions(listOf(1, 2)))
    .reduce(MobileSignalEvent.ActiveDataSubId(1))

private val previewDuoContent = DuoContent(
    DuoBattery(80, false, false), 4, null, 4, false, false,
    cellularSignalLevels = listOf(4, 2),
    cellularSignalRows = listOf(DuoSignalRow(1, 0, 4), DuoSignalRow(2, 1, 2)),
    activeDataSubId = 1
)

private fun signalPreviewSlots(
    input: StatusBarPreviewInput,
    config: IconSlotPolicyConfig,
    hidden: Set<Int>,
    replacementReady: Boolean
): List<String> {
    if (input.duoEnabled) return listOf(PREVIEW_DUO_SLOT)
    val visible = buildList {
        if (1 !in hidden) add(SLOT_SINGLE_SIM1)
        if (2 !in hidden) add(SLOT_SINGLE_SIM2)
    }
    if (!input.stackedEnabled || !replacementReady) return visible
    if (previewHidden(SLOT_STACKED, config)) return emptyList()
    return if (visible.size > 1) listOf(SLOT_STACKED) else visible
}

private fun previewHidden(slot: String, config: IconSlotPolicyConfig): Boolean =
    IconSlotPolicy.blocksSlot(slot, IconSurface.STATUS_BAR, config)

/**
 * The user's left-placed host slots, reduced to glyphs the catalog can draw.
 *
 * A left-placed slot stays out of the right
 * cluster even when it exceeds [PREVIEW_MAX_LEFT_SLOTS], because the hook hides it there too.
 */
private fun leftPreviewSlots(leftSlots: Set<String>): List<String> =
    leftSlots.filter { IconSlotCatalog.of(it) != null }.distinct()
