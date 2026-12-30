package com.takekazex.hypertweak.ui.page.systemui.icon

import com.takekazex.hypertweak.settings.contract.IconSettingsKeys
import com.takekazex.hypertweak.settings.contract.IconSlotPolicyConfig
import com.takekazex.hypertweak.settings.contract.IconTunerContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusBarPreviewModelTest {
    private fun input(
        position: Int = IconSlotPolicyConfig.POSITION_SYSTEM,
        customOrder: Set<String> = emptySet(),
        reorderHidden: Boolean = false,
        slotModes: Map<String, Int> = emptyMap(),
        extraHidden: Set<String> = emptySet(),
        leftSlots: Set<String> = emptySet(),
        stackedEnabled: Boolean = false,
        duoEnabled: Boolean = false,
        duoSizeDp: Float = 24f,
        hideMobileOnWifi: Boolean = false,
        hideWifiConnected: Boolean = false,
        useSeparateCellularType: Boolean = true,
        typeOrder: Int = 0,
        keepCellularTypeOnWifi: Boolean = true,
        hideSimOne: Boolean = false,
        rotationLockEnabled: Boolean = false
    ) = StatusBarPreviewInput(
        position = position,
        customOrder = customOrder,
        reorderHidden = reorderHidden,
        slotModes = slotModes,
        extraHidden = extraHidden,
        leftSlots = leftSlots,
        stackedEnabled = stackedEnabled,
        duoEnabled = duoEnabled,
        duoSizeDp = duoSizeDp,
        hideMobileOnWifi = hideMobileOnWifi,
        hideWifiConnected = hideWifiConnected,
        useSeparateCellularType = useSeparateCellularType,
        typeOrder = typeOrder,
        keepCellularTypeOnWifi = keepCellularTypeOnWifi,
        hideSimOne = hideSimOne,
        rotationLockEnabled = rotationLockEnabled
    )

    private fun allSlots(model: StatusBarPreviewModel) =
        model.leftSlots + model.indicatorSlots + model.coreSlots

    @Test
    fun leftToggleMovesTheSlotBesideTheClock() {
        val model = buildStatusBarPreview(input(leftSlots = setOf("bluetooth")))
        assertTrue(model.leftSlots.contains("bluetooth"))
        assertFalse(model.indicatorSlots.contains("bluetooth"))
        assertFalse(model.coreSlots.contains("bluetooth"))
    }

    @Test
    fun connectionSpeedIsTheLastLeftIcon() {
        val speed = IconTunerContract.slotsForLeftPreference(IconSettingsKeys.KEY_ICON_LEFT_NETWORK_SPEED)
        val model = buildStatusBarPreview(input(leftSlots = speed.toSet() + "zen"))
        assertEquals("network_speed", model.leftSlots.last())
    }

    @Test
    fun signalClusterPrecedesWifiAndBattery() {
        val core = buildStatusBarPreview(input()).coreSlots
        val signal = core.indexOf("preview_sim2")
        assertTrue(signal < core.indexOf("wifi"))
        assertTrue(core.indexOf("wifi") < core.indexOf("handle_battery"))
        // The ROM draws the battery in its own trailing container, so it is always last.
        assertEquals(core.last(), "handle_battery")
    }

    @Test
    fun duoFoldsTheCoreClusterIntoOneGlyph() {
        val model = buildStatusBarPreview(input(duoEnabled = true))
        val slots = allSlots(model)
        assertEquals(1, slots.count { it == PREVIEW_DUO_SLOT })
        assertFalse(slots.contains("wifi"))
        assertFalse(slots.contains("preview_sim1"))
        assertFalse(slots.contains("handle_battery"))
        // Duo carries the network type inside its glyph, so no separate label draws.
        assertFalse(model.showNetworkType)
    }

    @Test
    fun stackedSignalReplacesTheNativePair() {
        val slots = allSlots(buildStatusBarPreview(input(stackedEnabled = true)))
        assertTrue(slots.contains("hypertweak_stacked_mobile_icon"))
        assertFalse(slots.contains("preview_sim1"))
        assertFalse(slots.contains("preview_sim2"))
    }

}
