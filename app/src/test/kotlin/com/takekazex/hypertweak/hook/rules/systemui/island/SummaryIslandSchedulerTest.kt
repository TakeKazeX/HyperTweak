package com.takekazex.hypertweak.hook.rules.systemui.island
import com.takekazex.hypertweak.hook.rules.systemui.island.policy.SummaryIslandScheduler

import org.junit.Assert.*
import org.junit.Test

class SummaryIslandSchedulerTest {
    private fun SummaryIslandScheduler.selected(visible: List<String>, queued: List<String>): List<String> =
        select(visible, queued, (visible + queued).toSet()).visible

    @Test fun `third arriving task automatically fills capacity after two tasks were displayed`() {
        val scheduler = SummaryIslandScheduler()
        assertEquals(listOf("a", "b"), scheduler.selected(listOf("a", "b"), emptyList()))
        val selected = scheduler.select(listOf("a", "b"), listOf("new"), setOf("a", "b", "new"))
        assertEquals(listOf("a", "b"), selected.native)
        assertEquals("new", selected.extra)
    }

    @Test fun `new task fills third seat after a manual hide without restoring the hidden task`() {
        val scheduler = SummaryIslandScheduler()
        scheduler.commit(scheduler.plan(listOf("a", "b", "hidden"), emptyList(), false, "hidden")!!)
        assertEquals(listOf("a", "b"), scheduler.selected(listOf("a", "b"), listOf("hidden")))
        assertEquals(listOf("a", "b", "new"), scheduler.selected(listOf("a", "b"), listOf("hidden", "new")))
        assertTrue(scheduler.isHidden("hidden"))
    }

    @Test fun `fourth task fills the exact seat vacated by a hide`() {
        val policy = SummaryIslandScheduler()
        val before = listOf("media", "timer", "delivery")
        val change = policy.plan(before, listOf("fourth"), false, "timer")!!
        policy.commit(change)
        assertEquals(listOf("media", "fourth", "delivery"), change.visible)
        assertTrue(policy.isHidden("timer"))
        assertEquals(listOf("media", "fourth", "delivery"),
            policy.selected(change.visible, listOf("timer")))
        // Once every waiting task has had a turn, another hide can reduce the count.
        val next = policy.plan(change.visible, listOf("timer"), false, "fourth")!!
        assertEquals(listOf("media", "delivery"), next.visible)
    }

    @Test fun `three hides and three reveals each change exactly one task`() {
        val policy = SummaryIslandScheduler()
        var visible = listOf("media", "timer", "delivery")
        val queued = mutableListOf<String>()
        repeat(3) { step ->
            val change = policy.plan(visible, queued, false, null)!!
            policy.commit(change)
            visible = change.visible
            queued.add(change.task)
            visible = policy.selected(visible, queued)
            assertEquals(2 - step, visible.size)
            assertFalse(change.task in visible)
        }
        repeat(3) { step ->
            val change = policy.plan(visible, queued, true, null)!!
            policy.commit(change)
            visible = change.visible
            queued.remove(change.task)
            visible = policy.selected(visible, queued)
            assertEquals(step + 1, visible.size)
        }
        assertEquals(listOf("media", "timer", "delivery"), visible)
        assertTrue(queued.isEmpty())
    }

}
