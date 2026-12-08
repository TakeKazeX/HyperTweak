package com.takekazex.hypertweak.hook.rules.systemui.island

import com.takekazex.hypertweak.hook.rules.systemui.island.model.MusicDemandDimensions
import com.takekazex.hypertweak.hook.rules.systemui.island.model.SpectrumAdmissionInput
import com.takekazex.hypertweak.hook.rules.systemui.island.model.SpectrumDecision
import com.takekazex.hypertweak.hook.rules.systemui.island.policy.layout.ThreeIslandLayout
import com.takekazex.hypertweak.hook.rules.systemui.island.policy.spectrum.SpectrumAdmissionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumAdmissionPolicyTest {
    private val music = Any()
    private val extra = Any()
    private val big = Any()
    private val layout = ThreeIslandLayout(320, 430, 250, 770, false, 1200)
    private val demand = MusicDemandDimensions(padding = 25, icon = 62, margin = 3, cameraPadding = 3)
    private val widths = mapOf<Any, Int>(music to 50, extra to 60)
    private val keys = mapOf<Any, String>(music to "media", extra to "timer")

    private fun input(
        layout: ThreeIslandLayout = this.layout,
        extras: List<Any> = emptyList(),
        primary: Any? = music,
        expanded: Any? = null,
        fullFramesEmpty: Boolean = true,
        enabled: Boolean = true,
        mediaRendererAvailable: Boolean = true,
        matches: (Any) -> Boolean = { it === music },
        mediaAreasAvailable: (Any) -> Boolean = { true },
        demand: MusicDemandDimensions? = this.demand,
        keyOf: (Any) -> String? = keys::get,
        seatLeft: (String?) -> Boolean? = { true },
        widthOf: (Any) -> Int = { widths[it] ?: 0 },
        otherWidth: Int = 0,
    ) = SpectrumAdmissionInput(
        enabled = enabled,
        layout = layout,
        extras = extras,
        primary = primary,
        expanded = expanded,
        big = big,
        fullFramesEmpty = fullFramesEmpty,
        mediaRendererAvailable = mediaRendererAvailable,
        matches = matches,
        mediaAreasAvailable = mediaAreasAvailable,
        demandOf = { demand },
        keyOf = keyOf,
        seatLeft = seatLeft,
        nativeSmallWidth = { view -> if (view === extra && otherWidth > 0) otherWidth else widthOf(view) },
        gap = 20,
        clock = 100,
        battery = 100,
        safeLeft = 0,
        safeRight = 0,
    )

    @Test fun `paired demand is admitted on the current left seat without moving it`() {
        val decision = SpectrumAdmissionPolicy.evaluate(input()) as SpectrumDecision.Admitted
        assertEquals(music, decision.view)
        assertTrue(decision.seat.left)
        assertEquals(186, decision.demand.width)
        assertEquals(114, decision.seat.frame.x)
        assertEquals(186, decision.seat.frame.width)
        assertTrue(!decision.compactFallback)
        assertEquals(186, decision.returnGeometry.content.width)
    }

    @Test fun `both demand tiers failing retains the native cover and side seats`() {
        val decision = SpectrumAdmissionPolicy.evaluate(input(layout = layout.copy(bigX = 200)))
        assertTrue(decision is SpectrumDecision.CoverOnly)
        assertTrue((decision as SpectrumDecision.CoverOnly).reason.contains("do not fit"))
    }

}
