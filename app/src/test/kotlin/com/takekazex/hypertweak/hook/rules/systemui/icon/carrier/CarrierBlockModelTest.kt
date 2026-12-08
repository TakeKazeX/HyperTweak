package com.takekazex.hypertweak.hook.rules.systemui.icon.carrier

import com.takekazex.hypertweak.presentation.icon.MobileSignalEvent
import com.takekazex.hypertweak.presentation.icon.MobileSignalModel
import com.takekazex.hypertweak.presentation.icon.MobileSignalState

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarrierBlockModelTest {
    /** 卡一 = slot 0, 卡二 = slot 1; the test doubles for `SubscriptionManager.getSlotIndex`. */
    private val slots = mapOf(101 to 0, 202 to 1)
    private val slotOf: (Int) -> Int = { subId -> slots[subId] ?: CarrierBlockPolicy.INVALID_SLOT }

    private fun dualSim(
        firstLevel: Int = 4,
        secondLevel: Int = 2,
        activeData: Int = 101,
        firstType: String? = "5G",
        secondType: String? = "4G",
        firstService: Boolean = true,
        secondService: Boolean = true
    ): MobileSignalState = MobileSignalState()
        .reduce(MobileSignalEvent.Subscriptions(listOf(101, 202)))
        .reduce(MobileSignalEvent.SignalModel(101, MobileSignalModel.cellular(firstLevel, 5)))
        .reduce(MobileSignalEvent.SignalModel(202, MobileSignalModel.cellular(secondLevel, 5)))
        .reduce(MobileSignalEvent.InService(101, firstService))
        .reduce(MobileSignalEvent.InService(202, secondService))
        .reduce(MobileSignalEvent.NetworkType(101, firstType))
        .reduce(MobileSignalEvent.NetworkType(202, secondType))
        .reduce(MobileSignalEvent.ActiveDataSubId(activeData))
        .reduce(MobileSignalEvent.DataConnected(101, true))
        .reduce(MobileSignalEvent.DataConnected(202, true))

    private fun resolve(
        state: MobileSignalState,
        wifiLevel: Int? = null,
        showNonDataType: Boolean = false,
        keepTypeOnWifi: Boolean = false,
        dataFirst: Boolean = false,
        networkOnFirstRow: Boolean = false
    ) = CarrierBlockPolicy.resolve(
        state = state,
        wifiLevel = wifiLevel,
        config = CarrierBlockConfig(
            showNonDataType = showNonDataType,
            keepTypeOnWifi = keepTypeOnWifi,
            dataFirst = dataFirst,
            networkOnFirstRow = networkOnFirstRow
        ),
        slotOf = slotOf
    )

    @Test
    fun rowsFollowPhysicalSlotsNotSubscriptionFlowOrder() {
        // The host reorders subscriptionOrder when the user swaps the default data SIM.
        val state = dualSim(activeData = 202)
        val reordered = state.reduce(MobileSignalEvent.Subscriptions(listOf(202, 101)))

        val rows = resolve(reordered)

        assertEquals(listOf(0, 1), rows.map { it.slot })
        assertEquals(listOf(101, 202), rows.map { it.subId })
        assertEquals(listOf(4, 2), rows.map { it.signalLevel })
    }

    @Test
    fun dataFirstReordersWholeRowsAndKeepsSlotAndSubscriptionIdentity() {
        val state = dualSim(activeData = 202).reduce(MobileSignalEvent.WifiAvailable(202, true))
        val rows = resolve(state, wifiLevel = 3, dataFirst = true)
        assertEquals(listOf(1, 0), rows.map { it.slot })
        assertEquals(listOf(202, 101), rows.map { it.subId })
        assertEquals(listOf(2, 4), rows.map { it.signalLevel })
        assertEquals(3, rows[0].wifiLevel)
        val single = resolve(state.reduce(MobileSignalEvent.Subscriptions(listOf(202))), 3, dataFirst = true)
        assertEquals(202, single.first().subId)
        val airplane = resolve(state.reduce(MobileSignalEvent.AirplaneMode(true)), 3, dataFirst = true)
        assertTrue(airplane[0].airplane)
        assertEquals(0, airplane[0].slot)
    }

    @Test
    fun typeFollowsTheActiveDataSimOnly() {
        val rows = resolve(dualSim(activeData = 202), showNonDataType = false)

        assertNull(rows[0].typeText)
        assertEquals("4G", rows[1].typeText)
    }

    @Test
    fun connectingWifiKeepsCellularInTheSingleSlotUntilTheDefaultRouteChanges() {
        val connecting = resolve(dualSim(activeData = 101), wifiLevel = 3)[0]
        assertNull(connecting.wifiLevel)
        assertEquals(CarrierNetworkMode.CELLULAR, CarrierNetworkChoice.select(
            cellular = connecting.hasType, wifiDefaultAndRendered = connecting.hasWifi,
            keepCellularType = false
        ))
        val defaultWifi = resolve(
            dualSim(activeData = 101).reduce(MobileSignalEvent.WifiAvailable(101, true)),
            wifiLevel = 3
        )[0]
        assertEquals(CarrierNetworkMode.WIFI, CarrierNetworkChoice.select(
            cellular = defaultWifi.hasType, wifiDefaultAndRendered = defaultWifi.hasWifi,
            keepCellularType = false
        ))
        assertEquals(CarrierNetworkMode.BOTH, CarrierNetworkChoice.select(
            cellular = defaultWifi.hasType, wifiDefaultAndRendered = defaultWifi.hasWifi,
            keepCellularType = true
        ))
        val waitingForLevel = resolve(
            dualSim(activeData = 101).reduce(MobileSignalEvent.WifiAvailable(101, true)),
            wifiLevel = null
        )[0]
        assertTrue(waitingForLevel.typeSuppressed)
        assertEquals(CarrierNetworkMode.EMPTY, CarrierNetworkChoice.select(
            cellular = waitingForLevel.hasType, wifiDefaultAndRendered = waitingForLevel.hasWifi,
            keepCellularType = false, cellularSuppressed = waitingForLevel.typeSuppressed
        ))
    }

}
