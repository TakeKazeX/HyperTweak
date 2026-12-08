package com.takekazex.hypertweak.presentation.icon

import com.takekazex.hypertweak.settings.contract.*
import org.junit.Assert.*
import org.junit.Test

class SimVisibilityTest {
    private val state = MobileSignalState()
        .reduce(MobileSignalEvent.Subscriptions(listOf(22, 11)))
        .reduce(MobileSignalEvent.ActiveDataSubId(22))
        .reduce(MobileSignalEvent.SignalModel(11, MobileSignalModel.cellular(3, 5)))
        .reduce(MobileSignalEvent.SignalModel(22, MobileSignalModel.cellular(4, 5)))
        .reduce(MobileSignalEvent.TypeSingleVisible(22, true))
    private val slotOf = mapOf(11 to 0, 22 to 1)::getValue

    @Test fun threeModesSeparateStatusBarFromControlCenter() {
        for (mode in 0..2) {
            val policy = NetworkIconVisibility(simOneMode = mode)
            assertEquals(if (mode == 0) emptySet<Int>() else setOf(11),
                policy.hiddenCellularIds(state, IconSurface.STATUS_BAR, false, slotOf))
            assertEquals(if (mode == 2) setOf(11) else emptySet<Int>(),
                policy.hiddenCellularIds(state, IconSurface.CONTROL_CENTER, false, slotOf))
            assertEquals(mode == 2, policy.hidesCarrier(0, state, slotOf))
            assertFalse(policy.hidesCarrier(1, state, slotOf))
        }
    }

    @Test fun nonDefaultFollowsDataSwitchAndStrongestOverlappingRuleWins() {
        val policy = NetworkIconVisibility(simOneMode = 1, nonDefaultSimMode = 2)
        assertTrue(policy.hidesCarrier(0, state, slotOf))
        val switched = state.reduce(MobileSignalEvent.ActiveDataSubId(11))
        assertFalse(policy.hidesCarrier(0, switched, slotOf))
        assertTrue(policy.hidesCarrier(1, switched, slotOf))
        assertEquals(setOf(11, 22), policy.hiddenCellularIds(switched, IconSurface.STATUS_BAR, false, slotOf))
        assertEquals(setOf(22), policy.hiddenCellularIds(switched, IconSurface.CONTROL_CENTER, false, slotOf))
        assertFalse(NetworkIconVisibility(nonDefaultSimMode = 2).hidesCarrier(0,
            state.reduce(MobileSignalEvent.Subscriptions(listOf(11))), slotOf))
    }

}
