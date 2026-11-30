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
    private val style = StackedTypeLabels.Style(hideType = false, customText = null, small5Ga = false)

    @Test fun everyRowShowsItsOwnLabelWhileTheHostShowsTheDataLabel() {
        assertEquals(listOf("4G", "5GA"), StackedTypeLabels.labels(state, listOf(11, 22), style))
        assertEquals(listOf("5GA", "4G"), StackedTypeLabels.labels(state, listOf(22, 11), style))
    }

    @Test fun hostGateHidesEveryRow() {
        val hidden = state.reduce(MobileSignalEvent.TypeSingleVisible(22, false))
        assertEquals(listOf(null, null), StackedTypeLabels.labels(hidden, listOf(11, 22), style))
        assertEquals(listOf(null, null), StackedTypeLabels.labels(state, listOf(11, 22), style.copy(hideType = true)))
        val airplane = state.reduce(MobileSignalEvent.AirplaneMode(true))
        assertEquals(listOf(null, null), StackedTypeLabels.labels(airplane, listOf(11, 22), style))
    }

    @Test fun rowsWithoutServiceOrLabelStayBlankAndCustomTextApplies() {
        val noService = state.reduce(MobileSignalEvent.InService(11, false))
        assertEquals(listOf(null, "5GA"), StackedTypeLabels.labels(noService, listOf(11, 22), style))
        assertEquals(listOf("X", "X"), StackedTypeLabels.labels(state, listOf(11, 22), style.copy(customText = "X")))
    }

    @Test fun wholeRowClaimHidesTheNativeRowInsteadOfKeepingTheTypeLabel() {
        val slotOf = mapOf(11 to 0, 22 to 1)::getValue
        val network = NetworkDisplayModel(state, slotOf = slotOf)
        for (rowLabels in listOf(false, true)) {
            val config = IconConfigDecoder.decode(mapOf<String, Any>(
                IconSettingsKeys.KEY_ICON_SIGNAL_STYLE to SignalStyle.STACKED.ordinal,
                IconSettingsKeys.KEY_ICON_STACKED_SIGNAL_STYLE to SignalSvgStyle.CAPSULE.storedValue,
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

    @Test fun perRowLabelsAreHomeStackedOnlyAndTogglingReplansPolicy() {
        fun decode(style: SignalStyle, labels: Int, artwork: SignalSvgStyle = SignalSvgStyle.CAPSULE) =
            IconConfigDecoder.decode(mapOf<String, Any>(
            IconSettingsKeys.KEY_ICON_SIGNAL_STYLE to style.ordinal,
            IconSettingsKeys.KEY_ICON_STACKED_SIGNAL_STYLE to artwork.storedValue,
            IconSettingsKeys.KEY_ICON_DUO_EXPANDED_SIGNAL_STYLE to 1,
            IconSettingsKeys.KEY_ICON_STACKED_TYPE_LABEL_STYLE to labels)::get)
        assertFalse(decode(SignalStyle.DUO, 1).stackedRowTypeLabels)
        assertTrue(decode(SignalStyle.STACKED, 1).stackedRowTypeLabels)
        assertFalse(decode(SignalStyle.STACKED, 1, SignalSvgStyle.HYPEROS3).stackedRowTypeLabels)
        assertFalse(decode(SignalStyle.STACKED, 1, SignalSvgStyle.IOS27).stackedRowTypeLabels)
        assertEquals(0, IconConfigDecoder.decode(mapOf<String, Any>(
            IconSettingsKeys.KEY_ICON_STACKED_TYPE_LABEL_STYLE to 7)::get).stacked.typeLabelStyle)
        val gaps = IconConfigDecoder.decode(mapOf<String, Any>(
            IconSettingsKeys.KEY_ICON_STACKED_BAR_GAP to 999f,
            IconSettingsKeys.KEY_ICON_STACKED_TYPE_GAP to Float.NaN)::get).stacked
        assertEquals(StackedSpacing.BAR_GAP_RANGE_DP.endInclusive, gaps.barGap)
        assertEquals(StackedSpacing.DEFAULT_TYPE_GAP_DP, gaps.typeGap)
        val domains = IconConfigReload.domains(decode(SignalStyle.STACKED, 0), decode(SignalStyle.STACKED, 1))
        assertTrue(domains!!.containsAll(setOf(IndependentIconDomain.POLICY, IndependentIconDomain.MOBILE_SIGNAL)))
    }
}
