package com.takekazex.hypertweak.hook.rules.systemui.icon.duo

import com.takekazex.hypertweak.presentation.icon.duo.DuoBattery
import com.takekazex.hypertweak.presentation.icon.duo.DuoNetwork
import com.takekazex.hypertweak.presentation.icon.duo.DuoPolicy
import com.takekazex.hypertweak.presentation.icon.duo.DuoSignalRow
import com.takekazex.hypertweak.presentation.icon.duo.DuoTransport

import com.takekazex.hypertweak.presentation.icon.MobileSignalEvent
import com.takekazex.hypertweak.presentation.icon.MobileSignalModel
import com.takekazex.hypertweak.presentation.icon.MobileSignalState
import org.junit.Assert.*
import org.junit.Test

class DuoPolicyTest {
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

    @Test fun noServiceAndZeroBarsAreDifferent() {
        val zero = mobile().reduce(MobileSignalEvent.SignalModel(11, MobileSignalModel.cellular(0, 5)))
        assertFalse(DuoPolicy.content(battery, zero, cellular)!!.noService)
        val disconnected = zero.reduce(MobileSignalEvent.InService(11, false))
        assertTrue(DuoPolicy.content(battery, disconnected, DuoNetwork(DuoTransport.WIFI, true, 4))!!.noService)
    }

}
