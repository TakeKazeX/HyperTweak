package com.takekazex.hypertweak.presentation.icon

import com.takekazex.hypertweak.settings.contract.IconSlotPolicyConfig
import com.takekazex.hypertweak.settings.contract.SignalStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class IconLayoutPlanTest {
    private val part = SlotPart.Slot("wifi")
    private val surface = PlanSurface.STATUS_BAR
    private val network = NetworkDisplayModel()

    @Test fun userHidingWinsOverReadyClaim() {
        val policy = IconSlotPolicyConfig(slotModes = mapOf("wifi" to 4))
        val claim = Claim(RendererId.DUO, surface, setOf(part), true, 10)
        val plan = IconLayoutPlan.plan(policy, SignalStyle.DUO, network, listOf(claim), listOf("wifi"))
        assertEquals(Ownership.Hidden("user"), plan[surface].owner(part))
    }

    @Test fun onlyReadyMatchingStyleClaimsCompeteByPriority() {
        val claims = listOf(
            Claim(RendererId.STACKED, surface, setOf(part), true, 100),
            Claim(RendererId.DUO, surface, setOf(part), false, 50),
            Claim(RendererId.CARRIER, surface, setOf(part), true, 5),
            Claim(RendererId.LEFT, surface, setOf(part), true, 5)
        )
        val plan = IconLayoutPlan.plan(IconSlotPolicyConfig(), SignalStyle.DUO, network, claims, listOf("wifi"))
        assertEquals(Ownership.Replaced(RendererId.CARRIER), plan[surface].owner(part))
        val noReady = IconLayoutPlan.plan(IconSlotPolicyConfig(), SignalStyle.NORMAL, network, claims.take(2), listOf("wifi"))
        assertEquals(Ownership.Native, noReady[surface].owner(part))
    }

}
