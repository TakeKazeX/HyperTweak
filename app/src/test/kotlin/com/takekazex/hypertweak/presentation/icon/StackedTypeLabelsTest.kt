package com.takekazex.hypertweak.presentation.icon

import com.takekazex.hypertweak.settings.contract.*
import org.junit.Assert.*
import org.junit.Test

class StackedTypeLabelsTest {
    private val state = MobileSignalState()
        .reduce(MobileSignalEvent.Subscriptions(listOf(11, 22)))
        .reduce(MobileSignalEvent.ActiveDataSubId(22))
        .reduce(MobileSignalEvent.SignalModel(11, MobileSignalModel.cellular(3, 5)))
        .reduce(MobileSignalEvent.SignalModel(22, MobileSignalModel.cellular(4, 5)))
        .reduce(MobileSignalEvent.InService(11, true))
        .reduce(MobileSignalEvent.InService(22, true))
        .reduce(MobileSignalEvent.NetworkType(11, "4G"))
        .reduce(MobileSignalEvent.NetworkType(22, "5GA"))
        .reduce(MobileSignalEvent.TypeSingleVisible(22, true))
    private val style = StackedTypeLabels.Style(hideType = false, small5Ga = false)

    @Test fun everyRowShowsItsOwnLabelWhileTheHostShowsTheDataLabel() {
        assertEquals(listOf("4G", "5GA"), StackedTypeLabels.labels(state, listOf(11, 22), style))
        assertEquals(listOf("5GA", "4G"), StackedTypeLabels.labels(state, listOf(22, 11), style))
    }

    @Test fun wholeRowClaimHidesTheNativeRowInsteadOfKeepingTheTypeLabel() {
        val slotOf = mapOf(11 to 0, 22 to 1)::getValue
        val network = NetworkDisplayModel(state, slotOf = slotOf)
        for (rowLabels in listOf(false, true)) {
            val config = IconConfigDecoder.decode(mapOf<String, Any>(
                IconSettingsKeys.KEY_ICON_SIGNAL_STYLE to SignalStyle.STACKED.ordinal,
                IconSettingsKeys.KEY_ICON_STACKED_SIGNAL_STYLE to SignalArtworkStyle.CAPSULE.storedValue,
                IconSettingsKeys.KEY_ICON_STACKED_TYPE_LABEL_STYLE to if (rowLabels) 1 else 0)::get)
            assertEquals(rowLabels, config.stackedRowTypeLabels)
            val claims = PlanSurface.entries.map { surface ->
                Claim(RendererId.STACKED, surface, listOf(11, 22).mapTo(linkedSetOf()) {
                    if (rowLabels) SlotPart.MobileRow(it) else SlotPart.MobileBars(it)
                }, true, 100)
            }
            val mask = network.nativeMask(IconLayoutPlan.plan(config, network, claims)[PlanSurface.STATUS_BAR])
            assertEquals(if (rowLabels) setOf(11, 22) else setOf(11), mask.hidden)
            assertEquals(if (rowLabels) emptySet<Int>() else setOf(22), mask.typeOnly)
        }
    }

}
