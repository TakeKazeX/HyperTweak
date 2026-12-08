package com.takekazex.hypertweak.hook.rules.systemui.icon

import com.takekazex.hypertweak.presentation.icon.MobileSignalEvent
import com.takekazex.hypertweak.presentation.icon.MobileSignalKind
import com.takekazex.hypertweak.presentation.icon.MobileSignalModel
import com.takekazex.hypertweak.presentation.icon.MobileSignalState
import com.takekazex.hypertweak.presentation.icon.NativeMobileMask
import com.takekazex.hypertweak.presentation.icon.NetworkIconVisibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MobileSignalStateTest {
    @Test
    fun stackedMaskKeepsOnlyTheDataRowTypeLabel() {
        val slotOf = mapOf(11 to 0, 22 to 1)::getValue
        val dual = MobileSignalState()
            .reduce(MobileSignalEvent.Subscriptions(listOf(11, 22)))
            .reduce(MobileSignalEvent.ActiveDataSubId(22))
            .reduce(MobileSignalEvent.SignalModel(11, MobileSignalModel.cellular(3, 5)))
            .reduce(MobileSignalEvent.SignalModel(22, MobileSignalModel.cellular(4, 5)))
            .reduce(MobileSignalEvent.TypeSingleVisible(22, true))
        val policy = NetworkIconVisibility()

        // Without published bars only the SIM rules mask native rows.
        assertEquals(NativeMobileMask(), policy.nativeMask(dual, slotOf, stackedPublished = false, ignoreSystemHide = false))
        // The data row stays as a type-only row while the host shows its standalone label.
        assertEquals(NativeMobileMask(hidden = setOf(11), typeOnly = setOf(22)),
            policy.nativeMask(dual, slotOf, stackedPublished = true, ignoreSystemHide = false))
        // When the host hides the label, the type-only row is hidden with the rest.
        val noLabel = dual.reduce(MobileSignalEvent.TypeSingleVisible(22, false))
        assertEquals(NativeMobileMask(hidden = setOf(11, 22), typeOnly = setOf(22)),
            policy.nativeMask(noLabel, slotOf, stackedPublished = true, ignoreSystemHide = false))
        // A hidden data SIM keeps neither its bars nor its label.
        assertEquals(NativeMobileMask(hidden = setOf(11, 22)),
            NetworkIconVisibility(hideSimTwo = true).nativeMask(dual, slotOf, true, false))
        // Native SIM hiding is the same policy without the stacked bars.
        assertEquals(NativeMobileMask(hidden = setOf(11)),
            NetworkIconVisibility(hideNonDefaultSim = true).nativeMask(dual, slotOf, false, false))
        val onWifi = dual.reduce(MobileSignalEvent.WifiAvailable(11, true))
        assertEquals(NativeMobileMask(hidden = setOf(11, 22)),
            NetworkIconVisibility(hideMobileOnWifi = true).nativeMask(onWifi, slotOf, false, false))
    }

    @Test
    fun dataSwitchChangesActiveIdButNeverSwapsSubscriptionRows() {
        val first = MobileSignalModel.cellular(level = 4, numberOfLevels = 5)
        val second = MobileSignalModel.cellular(level = 2, numberOfLevels = 5)
        var state = MobileSignalState()
            .reduce(MobileSignalEvent.Subscriptions(listOf(101, 202)))
            .reduce(MobileSignalEvent.SignalModel(101, first))
            .reduce(MobileSignalEvent.SignalModel(202, second))
            .reduce(MobileSignalEvent.InService(101, true))
            .reduce(MobileSignalEvent.InService(202, true))
            .reduce(MobileSignalEvent.OriginalVisibility(101, true, true))
            .reduce(MobileSignalEvent.OriginalVisibility(202, true, true))
            .reduce(MobileSignalEvent.ActiveDataSubId(101))

        assertEquals(listOf(101, 202), state.rows.map { it.subId })
        assertEquals(listOf(4, 2), state.rows.map { it.normalizedLevel })

        state = state.reduce(MobileSignalEvent.ActiveDataSubId(202))

        assertEquals(202, state.activeDataSubId)
        assertEquals(listOf(101, 202), state.rows.map { it.subId })
        assertEquals(listOf(4, 2), state.rows.map { it.normalizedLevel })
    }

    @Test
    fun emptyNoServiceAndSatelliteRemainDifferentStates() {
        assertEquals(MobileSignalKind.EMPTY, MobileSignalState().kind)

        val state = MobileSignalState()
            .reduce(MobileSignalEvent.Subscriptions(listOf(1, 2, 3)))
            .reduce(MobileSignalEvent.SignalModel(1, MobileSignalModel.cellular(0, 5)))
            .reduce(MobileSignalEvent.InService(1, false))
            .reduce(MobileSignalEvent.SignalModel(2, MobileSignalModel.satellite(2, 5)))

        assertEquals(MobileSignalKind.NO_SERVICE, state.subscriptions.getValue(1).kind)
        assertEquals(MobileSignalKind.SATELLITE, state.subscriptions.getValue(2).kind)
        assertEquals(MobileSignalKind.UNKNOWN, state.subscriptions.getValue(3).kind)
        assertFalse(state.canRenderReplacement())
    }

}
