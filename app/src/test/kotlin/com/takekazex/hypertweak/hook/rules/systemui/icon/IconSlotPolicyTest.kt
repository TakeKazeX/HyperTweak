package com.takekazex.hypertweak.hook.rules.systemui.icon

import com.takekazex.hypertweak.settings.contract.IconSlotMode
import com.takekazex.hypertweak.settings.contract.IconSlotPolicy
import com.takekazex.hypertweak.settings.contract.IconSlotPolicyConfig
import com.takekazex.hypertweak.settings.contract.IconSurface
import com.takekazex.hypertweak.ui.page.systemui.icon.IconSlotCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IconSlotPolicyTest {
    @Test fun hostCatalogReservesStackedSlotWithoutMovingIndicesAcrossStyleSwitches() {
        val native = listOf("alarm_clock", "mobile", "wifi", "handle_battery")
        val policy = IconSlotPolicyConfig(position = IconSlotPolicyConfig.POSITION_CUSTOM,
            customOrderEntries = setOf("0:wifi", "1:hypertweak_stacked_mobile_icon", "2:mobile"))
        val normal = IconSlotPolicy.normalizeHostCatalog(native, native, policy)
        assertTrue(normal.contains("hypertweak_stacked_mobile_icon"))
        val stacked = IconSlotPolicy.normalizeHostCatalog(native, normal,
            policy.copy(enabledModuleSlots = setOf("hypertweak_stacked_mobile_icon")))
        assertEquals(normal, stacked)
        assertEquals(stacked, IconSlotPolicy.normalizeHostCatalog(native, stacked, policy))
        assertEquals(native.toSet(), normal.filterNot { it == "hypertweak_stacked_mobile_icon" }.toSet())
    }

    @Test
    fun editingOrderRetainsSlotsOutsideTheEditorAtTheirOldPositions() {
        val previous = setOf("0:wifi", "1:vendor_a", "2:mobile", "3:vendor_b", "4:zen")
        val saved = IconSlotPolicy.editedOrderEntries(listOf("zen", "mobile", "wifi", "alarm_clock"), previous)
        assertEquals(listOf("zen", "vendor_a", "mobile", "vendor_b", "wifi", "alarm_clock"),
            IconSlotPolicy.parseLegacyOrder(saved).map { it.slot })
    }

    @Test
    fun twoLineKeepsRequestedStatusExceptionsAboveOtherIndicators() {
        val networkSlots = IconSlotCatalog.slots
            .filter { IconSlotPolicy.isTwoLineUpperSlot(it) }
            .toSet()
        assertEquals(setOf(
            "hypertweak_stacked_mobile_icon",
            "mobile", "demo_mobile", "wifi", "demo_wifi", "network_speed", "airplane", "ethernet", "no_sim", "alarm_clock", "hotspot", "location", "gps", "nfc"
        ), networkSlots)
        for (slot in listOf("zen", "quiet", "mute", "volume", "bluetooth", "headset", "wireless_headset", "vpn", "future_indicator")) {
            assertFalse("$slot belongs in the lower row", IconSlotPolicy.isTwoLineUpperSlot(slot))
        }
    }

    @org.junit.Test fun headsetExplicitVisibilitySurvivesObserverRefresh() {
        for (slot in listOf("headset", "wireless_headset")) {
            val config = IconSlotPolicyConfig(slotModes = mapOf(slot to IconSlotMode.STATUS_BAR_ONLY.value))
            org.junit.Assert.assertFalse(IconSlotPolicy.classicBlocked(slot, IconSurface.STATUS_BAR, true, config, emptySet()))
            org.junit.Assert.assertTrue(IconSlotPolicy.classicBlocked(slot, IconSurface.CONTROL_CENTER, false, config, emptySet()))
            org.junit.Assert.assertTrue(IconSlotPolicy.classicBlocked(slot, IconSurface.STATUS_BAR, true, IconSlotPolicyConfig(), emptySet()))
            org.junit.Assert.assertTrue(IconSlotPolicy.classicBlocked(slot, IconSurface.STATUS_BAR, false, config, setOf(slot)))
            org.junit.Assert.assertTrue(IconSlotPolicy.classicBlocked(slot, IconSurface.STATUS_BAR, true, config, emptySet(), minimalism = true))
        }
    }

    /**
     * The order page shows [IconSlotPolicy.displayOrder] and stores
     * [IconSlotPolicy.orderEntries]; a drag must survive that round trip, and an entry the catalog
     * cannot draw must stay in the stored set instead of being dropped by the next write.
     */
    @Test
    fun displayedOrderRoundTripsThroughTheStoredWireFormat() {
        val catalog = listOf("mobile", "wifi", "hotspot", "nfc")
        assertEquals(catalog, IconSlotPolicy.displayOrder(emptySet(), catalog))
        assertEquals(
            listOf("wifi", "mobile", "hotspot", "nfc"),
            IconSlotPolicy.displayOrder(setOf("0:wifi"), catalog)
        )

        val stored = setOf("0:wifi", "1:mute")
        assertEquals(
            listOf("wifi", "mobile", "hotspot", "nfc"),
            IconSlotPolicy.displayOrder(stored, catalog)
        )
        val dragging = listOf("nfc", "wifi", "mobile", "hotspot")
        val written = IconSlotPolicy.orderEntries(dragging + listOf("mute"))
        assertEquals(
            dragging + listOf("mute"),
            IconSlotPolicy.parseLegacyOrder(written).map { it.slot }
        )
        assertEquals(dragging, IconSlotPolicy.displayOrder(written, catalog))
    }

    /**
     * `icon_ext_blocked` is HIDE_EVERYWHERE, so folding it must not outrank the per-slot dropdown:
     * the settings page offers that same mode, and a legacy entry that overrode it made the slot
     * impossible to unhide.
     */
    @Test
    fun legacyExtraHiddenFoldsInAsADefaultNotAnOverride() {
        val folded = IconSlotPolicy.foldExtraHiddenIntoModes(
            mapOf("wifi" to IconSlotMode.SHOW_EVERYWHERE.value),
            listOf("wifi", "zen")
        )
        assertEquals(IconSlotMode.SHOW_EVERYWHERE.value, folded["wifi"])
        assertEquals(IconSlotMode.HIDE_EVERYWHERE.value, folded["zen"])

        val config = IconSlotPolicyConfig(
            slotModes = folded,
            extraHiddenSlots = emptySet()
        )
        assertEquals(IconSlotMode.HIDE_EVERYWHERE, IconSlotPolicy.modeFor("zen", config.slotModes))
        assertEquals(
            listOf("zen"),
            IconSlotPolicy.blockedFor(IconSurface.STATUS_BAR, listOf("wifi", "zen"), config)
        )
    }

}
