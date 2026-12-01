package com.takekazex.hypertweak.hook.rules.systemui.icon.duo

import com.takekazex.hypertweak.presentation.icon.duo.BatteryTone
import com.takekazex.hypertweak.presentation.icon.duo.DuoBattery
import com.takekazex.hypertweak.presentation.icon.duo.DuoExpandedStyle
import com.takekazex.hypertweak.presentation.icon.duo.DuoNetwork
import com.takekazex.hypertweak.presentation.icon.duo.DuoNetworkDestination
import com.takekazex.hypertweak.presentation.icon.duo.DuoPolicy
import com.takekazex.hypertweak.presentation.icon.duo.DuoSignalRow
import com.takekazex.hypertweak.presentation.icon.duo.DuoSurface
import com.takekazex.hypertweak.presentation.icon.duo.DuoTransport

import com.takekazex.hypertweak.presentation.icon.MobileSignalEvent
import com.takekazex.hypertweak.presentation.icon.MobileSignalModel
import com.takekazex.hypertweak.presentation.icon.MobileSignalState
import org.junit.Assert.*
import org.junit.Test

class DuoPolicyTest {
    @Test fun performanceModeUsesHostColourWithNativeStatePriority() {
        val hostColor = 0xff123456.toInt()
        assertEquals(BatteryTone.PERFORMANCE, DuoBattery(80, false, false, hostColor).tone)
        assertEquals(BatteryTone.PERFORMANCE, DuoBattery(10, false, false, hostColor).tone)
        assertEquals(BatteryTone.CHARGING, DuoBattery(10, true, false, hostColor).tone)
        assertEquals(BatteryTone.POWER_SAVE, DuoBattery(10, false, true, hostColor).tone)
        assertEquals(BatteryTone.LOW, DuoBattery(10, false, false, null).tone)
        assertEquals(hostColor, DuoBattery(80, false, false, hostColor).performanceColor)
    }

    @Test fun keepDuoNeverLeaksLeadingPercentIntoAnyGestureSurface() {
        DuoSurface.entries.forEach { surface ->
            assertFalse(DuoPolicy.leadingPercent(surface, DuoExpandedStyle.KEEP_DUO, true))
        }
        assertTrue(DuoPolicy.leadingPercent(DuoSurface.COLLAPSED_PROXY, DuoExpandedStyle.RESTORE_NATIVE, true))
        assertTrue(DuoPolicy.leadingPercent(DuoSurface.EXPANDED, DuoExpandedStyle.RESTORE_NATIVE, true))
        assertFalse(DuoPolicy.leadingPercent(DuoSurface.HOME, DuoExpandedStyle.RESTORE_NATIVE, true))
        assertFalse(DuoPolicy.leadingPercent(DuoSurface.COLLAPSED_PROXY, DuoExpandedStyle.RESTORE_NATIVE, false))
    }

    @Test fun expandedNetworkReturnsToItsOwner() {
        assertEquals(DuoNetworkDestination.CARRIER, DuoPolicy.networkDestination(true))
        assertEquals(DuoNetworkDestination.NATIVE, DuoPolicy.networkDestination(false))
    }

    private val battery = DuoBattery(60, false, false)
    private val cellular = DuoNetwork(DuoTransport.CELLULAR, true)
    private fun mobile(): MobileSignalState = MobileSignalState()
        .reduce(MobileSignalEvent.Subscriptions(listOf(11, 22)))
        .reduce(MobileSignalEvent.SignalModel(11, MobileSignalModel.cellular(4, 5)))
        .reduce(MobileSignalEvent.SignalModel(22, MobileSignalModel.cellular(1, 5)))
        .reduce(MobileSignalEvent.InService(11, true))
        .reduce(MobileSignalEvent.InService(22, true))
        .reduce(MobileSignalEvent.NetworkType(11, "5G-A"))
        .reduce(MobileSignalEvent.NetworkType(22, "4G"))
        .reduce(MobileSignalEvent.ActiveDataSubId(11))
        .reduce(MobileSignalEvent.DataConnected(11, true))
        .reduce(MobileSignalEvent.DataConnected(22, true))

    @Test fun rowsFollowPhysicalSlotsAcrossSubscriptionAndDataSimReordering() {
        val reversed = mobile().reduce(MobileSignalEvent.Subscriptions(listOf(22, 11)))
        val slotOf: (Int) -> Int = { if (it == 11) 0 else 1 }
        val first = DuoPolicy.content(battery, reversed, cellular, slotOf = slotOf)!!
        val switched = DuoPolicy.content(battery, reversed.reduce(MobileSignalEvent.ActiveDataSubId(22)), cellular, slotOf = slotOf)!!
        assertEquals(listOf(11, 22), first.cellularSignalRows.map { it.subId })
        assertEquals(first.cellularSignalRows, switched.cellularSignalRows)
        assertEquals("4G", switched.networkLabel)
        val onlySecond = reversed.reduce(MobileSignalEvent.ActiveDataSubId(22))
            .reduce(MobileSignalEvent.Subscriptions(listOf(22)))
        val single = DuoPolicy.content(battery, onlySecond, cellular, slotOf = slotOf)!!
        assertEquals(listOf(DuoSignalRow(22, 1, 1)), single.cellularSignalRows)
    }

    @Test fun switchingDataSimUpdatesBothDotsAndNetworkLabel() {
        assertEquals(4, DuoPolicy.content(battery, mobile(), cellular)?.mobileLevel)
        val switched = mobile().reduce(MobileSignalEvent.ActiveDataSubId(22))
        val result = DuoPolicy.content(battery, switched, cellular)!!
        assertEquals(1, result.mobileLevel)
        assertEquals("4G", result.networkLabel)
        assertEquals(listOf(11, 22), switched.subscriptionOrder)
    }

    @Test fun dataFirstKeepsTheActiveSimInTheLargeSignalRow() {
        val switched = mobile().reduce(MobileSignalEvent.ActiveDataSubId(22))
            .reduce(MobileSignalEvent.Subscriptions(listOf(22, 11)))
        val slotOf: (Int) -> Int = { if (it == 11) 0 else 1 }
        val dataFirst = DuoPolicy.content(battery, switched, cellular, true, slotOf = slotOf)!!
        assertEquals(listOf(22, 11), dataFirst.cellularSignalRows.map { it.subId })
        assertEquals(listOf(1, 4), dataFirst.cellularSignalLevels)
        assertEquals(1, dataFirst.mobileLevel)
        assertEquals("4G", dataFirst.networkLabel)
        val slotOrder = DuoPolicy.content(battery, switched, cellular, false, slotOf = slotOf)!!
        assertEquals(listOf(11, 22), slotOrder.cellularSignalRows.map { it.subId })
        val wifi = DuoPolicy.content(battery, switched, DuoNetwork(DuoTransport.WIFI, true, 3), true, slotOf = slotOf)!!
        assertEquals(22, wifi.activeDataSubId)
        assertEquals(1, wifi.mobileLevel)
    }

    @Test fun deviceWithoutSimKeepsTheBatteryAndWifiSurface() {
        val noSim = MobileSignalState()
        val wifi = DuoPolicy.content(battery, noSim, DuoNetwork(DuoTransport.WIFI, true, 3))!!
        assertEquals(3, wifi.wifiLevel)
        assertTrue(wifi.noService)
        assertTrue(wifi.cellularSignalLevels.isEmpty())
        assertFalse(wifi.noInternet)
        assertTrue(DuoPolicy.dotRows(wifi, true).isEmpty())
        val offline = DuoPolicy.content(battery, noSim, DuoNetwork(DuoTransport.NONE))!!
        assertNull(offline.wifiLevel)
        assertTrue(offline.noInternet)
        // The network collector may not have reported yet; a battery-only surface is still valid.
        val unknown = DuoPolicy.content(battery, noSim, DuoNetwork(DuoTransport.UNKNOWN))!!
        assertNull(unknown.wifiLevel)
        assertFalse(unknown.noInternet)
    }

    @Test fun removedOrUnknownDataSimCannotShowTheLastKnownSim() {
        assertNull(DuoPolicy.content(battery, mobile().reduce(MobileSignalEvent.Subscriptions(listOf(22))), cellular))
        assertNull(DuoPolicy.content(battery, mobile().reduce(MobileSignalEvent.ActiveDataSubId(999)), cellular))
    }

    @Test fun connectedWifiCannotOverrideDefaultCellularTransport() {
        val result = DuoPolicy.content(battery, mobile(), cellular.copy(wifiLevel = 4))!!
        assertNull(result.wifiLevel)
        assertEquals("5G-A", result.networkLabel)
        assertEquals(4, result.mobileLevel)
    }

    @Test fun unvalidatedWifiStaysWifiAndKeepsMainDataSimSignal() {
        val result = DuoPolicy.content(battery, mobile(), DuoNetwork(DuoTransport.WIFI, false, 2))!!
        assertEquals(2, result.wifiLevel)
        assertNull(result.networkLabel)
        assertTrue(result.noInternet)
        assertEquals(4, result.mobileLevel)
    }

    @Test fun systemWifiFallbackUsesCellularEvenWithStaleWifiState() {
        val wifi = DuoNetwork(DuoTransport.WIFI, false, 4, true)
        val fallback = DuoPolicy.content(battery, mobile(), wifi.copy(
            transport = DuoTransport.CELLULAR, validated = true))!!
        assertNull(fallback.wifiLevel)
        assertEquals("5G-A", fallback.networkLabel)
        assertEquals(listOf(4, 1), fallback.cellularSignalLevels)
    }

    @Test fun unvalidatedCellularAndLostRoutePreserveRealSignalLevels() {
        val unreachable = DuoPolicy.content(battery, mobile(), cellular.copy(validated = false))!!
        assertEquals("5G-A", unreachable.networkLabel)
        assertEquals(listOf(4, 1), unreachable.cellularSignalLevels)
        val withoutType = DuoPolicy.content(battery,
            mobile().reduce(MobileSignalEvent.NetworkType(11, null)), cellular.copy(validated = false))!!
        assertNull(withoutType.networkLabel)
        assertTrue(withoutType.hasCellularSignal)
        assertEquals(listOf(4, 1), withoutType.cellularSignalLevels)
        val lost = DuoPolicy.content(battery, mobile(), DuoNetwork(DuoTransport.NONE, wifiLevel = 4))!!
        assertNull(lost.wifiLevel)
        assertNull(lost.networkLabel)
        assertTrue(lost.hasCellularSignal)
        assertEquals(listOf(4, 1), lost.cellularSignalLevels)
        val recovered = DuoPolicy.content(battery, mobile(), cellular)!!
        assertEquals(unreachable.cellularSignalRows, recovered.cellularSignalRows)
    }

    @Test fun radiosNotCarryingDataKeepSignalWithoutStaleType() {
        val idle = mobile().reduce(MobileSignalEvent.DataConnected(11, false))
        for (network in listOf(DuoNetwork(DuoTransport.NONE), cellular)) {
            val content = DuoPolicy.content(battery, idle, network)!!
            assertNull(content.networkLabel)
            assertTrue(content.hasCellularSignal)
            assertEquals(listOf(4, 1), content.cellularSignalLevels)
        }
    }

    @Test fun knownOfflineDuoSurvivesMissingActiveDataSubscription() {
        val idle = mobile().reduce(MobileSignalEvent.DataConnected(11, false))
        val offline = DuoNetwork(DuoTransport.NONE)
        val retained = DuoPolicy.content(battery, idle, offline, showTypeWhenDisconnected = true)!!
        assertEquals("5G-A", retained.networkLabel)
        val withoutDataSim = idle.reduce(MobileSignalEvent.ActiveDataSubId(-1))
        val result = DuoPolicy.content(battery, withoutDataSim, offline, showTypeWhenDisconnected = true)!!
        assertNull(result.networkLabel)
        assertTrue(result.noInternet)
        assertEquals(2, result.cellularSignalRows.size)
    }

    @Test fun wifiDotsRetainTheActiveDataSimForTheirHandoff() {
        val wifi = DuoNetwork(DuoTransport.WIFI, true, 4)
        val before = DuoPolicy.content(battery, mobile(), wifi)!!
        val after = DuoPolicy.content(battery, mobile().reduce(MobileSignalEvent.ActiveDataSubId(22)), wifi)!!
        assertEquals(11, before.activeDataSubId)
        assertEquals(22, after.activeDataSubId)
        assertEquals(1, after.mobileLevel)
        assertEquals(listOf(11, 22), after.cellularSignalRows.map { it.subId })
    }

    @Test fun hiddenWifiGlyphLeavesTheCentreToTheVisibleCellularSignal() {
        val wifi = DuoPolicy.content(battery, mobile(), DuoNetwork(DuoTransport.WIFI, true, 4))!!
        val remaining = DuoPolicy.applyVisibility(wifi, setOf(11), hideWifi = true)
        assertNull(remaining.wifiLevel)
        assertTrue(remaining.hasCellularSignal)
        assertEquals(listOf(22), remaining.cellularSignalRows.map { it.subId })
        assertTrue(DuoPolicy.dotRows(remaining, true).isEmpty())

        // Without a visible SIM the hidden Wi-Fi keeps the route and leaves the centre blank.
        val hidden = DuoPolicy.applyVisibility(wifi, setOf(11, 22), hideWifi = true)
        assertEquals(4, hidden.wifiLevel)
        assertNull(hidden.wifiLevelToDraw)
        assertFalse(hidden.hasCellularSignal)
        assertTrue(DuoPolicy.dotRows(hidden, true).isEmpty())

        // Airplane mode keeps its empty centre with the aircraft below.
        val airplane = DuoPolicy.content(battery, mobile().reduce(MobileSignalEvent.AirplaneMode(true)),
            DuoNetwork(DuoTransport.WIFI, true, 4))
        assertEquals(4, DuoPolicy.applyVisibility(airplane!!, emptySet(), hideWifi = true).wifiLevel)
    }

    @Test fun unknownWifiOrDefaultTransportRestoresNativeInsteadOfGuessing() {
        // Wi-Fi transport without a host level means the host model is not ready yet.
        assertNull(DuoPolicy.content(battery, mobile(), DuoNetwork(DuoTransport.WIFI, true)))
        // A radio strength value cannot invent a default route.
        for (type in listOf(DuoTransport.UNKNOWN, DuoTransport.OTHER)) {
            assertNull(DuoPolicy.content(battery, mobile(), DuoNetwork(type, true, 4)))
        }
    }

    @Test fun vpnUsesHostDataStateAndKeepsNoServiceSupported() {
        val connectedMobile = mobile()
            .reduce(MobileSignalEvent.InService(11, true))
            .reduce(MobileSignalEvent.DataConnected(11, true))
        val connected = DuoPolicy.content(battery, connectedMobile, DuoNetwork(DuoTransport.VPN, true, wifiDefault = false))!!
        assertEquals("5G-A", connected.networkLabel)
        assertFalse(connected.noInternet)

        // Without a host data connection the VPN path cannot confirm cellular, so fall back.
        val idle = mobile().reduce(MobileSignalEvent.DataConnected(11, false))
        assertNull(DuoPolicy.content(battery, idle, DuoNetwork(DuoTransport.VPN, true, wifiDefault = false))?.networkLabel)

        // No default data network is a supported Duo state, not a fallback.
        val offline = mobile().reduce(MobileSignalEvent.InService(11, false))
        val noService = DuoPolicy.content(battery, offline, DuoNetwork(DuoTransport.NONE, false))!!
        assertTrue(noService.noService)
        assertTrue(noService.hasCellularSignal)
        assertEquals(-1, noService.cellularSignalLevels.first())
    }

    @Test fun vpnUsesHostDefaultRouteRatherThanWifiAssociation() {
        val data = mobile().reduce(MobileSignalEvent.DataConnected(11, true))
        val wifi = DuoPolicy.content(battery, data, DuoNetwork(DuoTransport.VPN, true, 3, true))!!
        assertEquals(3, wifi.wifiLevel)
        val cell = DuoPolicy.content(battery, data, DuoNetwork(DuoTransport.VPN, true, 3, false))!!
        assertNull(cell.wifiLevel)
        assertEquals("5G-A", cell.networkLabel)
        assertNull(DuoPolicy.content(battery, data, DuoNetwork(DuoTransport.VPN, true, 3)))
    }

    @Test fun collapsedProxyAlwaysMatchesHomeInBothPanelModes() {
        for (style in DuoExpandedStyle.entries) {
            assertTrue(DuoPolicy.replaces(DuoSurface.COLLAPSED_PROXY, style))
            assertTrue(DuoPolicy.replaces(DuoSurface.HOME, style))
        }
        assertFalse(DuoPolicy.replaces(DuoSurface.EXPANDED, DuoExpandedStyle.RESTORE_NATIVE))
    }

    @Test fun carrierOwnershipDoesNotOverrideTheExpandedDuoChoice() {
        for (style in DuoExpandedStyle.entries) {
            assertEquals(style == DuoExpandedStyle.KEEP_DUO,
                DuoPolicy.replaces(DuoSurface.EXPANDED, style))
            assertTrue(DuoPolicy.replaces(DuoSurface.HOME, style))
            assertTrue(DuoPolicy.replaces(DuoSurface.COLLAPSED_PROXY, style))
        }
    }

    @Test fun noServiceAndZeroBarsAreDifferent() {
        val zero = mobile().reduce(MobileSignalEvent.SignalModel(11, MobileSignalModel.cellular(0, 5)))
        assertFalse(DuoPolicy.content(battery, zero, cellular)!!.noService)
        val disconnected = zero.reduce(MobileSignalEvent.InService(11, false))
        assertTrue(DuoPolicy.content(battery, disconnected, DuoNetwork(DuoTransport.WIFI, true, 4))!!.noService)
    }

    @Test fun airplaneKeepsConnectedWifiWithoutAnySubscription() {
        val state = DuoPolicy.content(battery, MobileSignalState(airplaneMode = true),
            DuoNetwork(transport = DuoTransport.WIFI, wifiLevel = 3, validated = true))!!
        assertTrue(state.airplaneMode)
        assertEquals(3, state.wifiLevel)
        assertEquals(0, state.mobileLevel)
        assertFalse(state.noInternet)
        assertNull(state.networkLabel)
    }

    @Test fun airplaneKeepsDuoWhileSatelliteAndUnknownBatteryFallBack() {
        // Airplane mode is a supported Duo state: the glyph degrades to "no bars, no internet"
        // instead of dropping back to the native icons.
        val airplane = DuoPolicy.content(battery, mobile().reduce(MobileSignalEvent.AirplaneMode(true)), cellular)!!
        assertTrue(airplane.airplaneMode)
        assertEquals(0, airplane.mobileLevel)
        assertFalse(airplane.noService)
        assertFalse(airplane.noInternet)
        assertNull(DuoPolicy.content(battery, mobile().reduce(MobileSignalEvent.NonTerrestrial(11, true)), cellular))
        assertNull(DuoPolicy.content(null, mobile(), cellular))
        assertNull(DuoPolicy.content(battery.copy(percent = 101), mobile(), cellular))
    }

    @Test fun batteryPriorityAndHostLowThreshold() {
        assertEquals(BatteryTone.CHARGING, DuoBattery(10, true, true).tone)
        assertEquals(BatteryTone.POWER_SAVE, DuoBattery(10, false, true).tone)
        assertEquals(BatteryTone.LOW, DuoBattery(19, false, false).tone)
        assertEquals(BatteryTone.NORMAL, DuoBattery(20, false, false).tone)
    }

    @Test fun restoreExpandedLeavesHomeReplacementAndUnsupportedSurfacesAlone() {
        assertTrue(DuoPolicy.replaces(DuoSurface.HOME, DuoExpandedStyle.RESTORE_NATIVE))
        assertFalse(DuoPolicy.replaces(DuoSurface.EXPANDED, DuoExpandedStyle.RESTORE_NATIVE))
        assertTrue(DuoPolicy.replaces(DuoSurface.EXPANDED, DuoExpandedStyle.KEEP_DUO))
        assertFalse(DuoPolicy.replaces(DuoSurface.UNSUPPORTED, DuoExpandedStyle.KEEP_DUO))
    }

    @Test fun hostTypeMissingOrUnboundedCannotBecomeAnInvented5GLabel() {
        for (label in listOf(null, "", "unknownnetworktype", "5G\n4G")) {
            assertNull(DuoPolicy.content(battery, mobile().reduce(MobileSignalEvent.NetworkType(11, label)), cellular))
        }
    }
}
