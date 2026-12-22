package com.takekazex.hypertweak.hook.runtime.settings

import org.junit.Assert.*
import org.junit.Test

class SettingsReloadDispatcherTest {
    private class Loop {
        val tasks = linkedMapOf<Runnable, Long>()
        val failures = arrayListOf<String>()
        val reload = SettingsReloadDispatcher({ task, delay -> tasks[task] = delay },
            { tasks.remove(it) }, { id, _ -> failures += id })
        fun tick() { val work = tasks.keys.toList(); tasks.clear(); work.forEach(Runnable::run) }
    }
    @Test fun rapidTogglesCoalesceAndApplyLatestCommittedValueOnce() {
        val loop = Loop()
        var enabled = false
        val applied = arrayListOf<Boolean>()
        loop.reload.register("island") { applied += enabled; true }
        repeat(10) { enabled = !enabled; loop.reload.request(setOf("island")) }
        assertEquals(1, loop.tasks.size)
        loop.tick()
        assertEquals(listOf(false), applied)
        assertTrue(loop.tasks.isEmpty())
        enabled = true
        loop.reload.request(setOf("island")); loop.tick()
        assertEquals(listOf(false, true), applied)
    }

    @Test fun keyedRefreshNeverRunsAnotherGroupsFeatureKeys() {
        val loop = Loop()
        val seen = linkedMapOf<String, Set<String>>()
        loop.reload.register("header") { keys -> seen["header"] = keys; true }
        loop.reload.register("lockscreen") { keys -> seen["lockscreen"] = keys; true }
        loop.reload.request(setOf("header"), setOf("seconds"))
        loop.reload.request(setOf("lockscreen"), setOf("bottom_text"))
        loop.tick()
        assertEquals(setOf("seconds"), seen["header"])
        assertEquals(setOf("bottom_text"), seen["lockscreen"])
    }

    @Test fun featureEnableRunsBeforeAndDisableAfterParticipants() {
        val order = arrayListOf<String>()
        val tasks = linkedMapOf<Runnable, Long>()
        val reload = SettingsReloadDispatcher({ task, delay -> tasks[task] = delay }, { tasks.remove(it) },
            { _, _ -> }, beforeParticipants = { order += "enable" }, afterParticipants = { order += "disable" })
        reload.register("a") { order += "a"; true }
        reload.register("b") { order += "b"; true }
        reload.request(setOf("a", "b"))
        tasks.keys.toList().also { tasks.clear() }.forEach(Runnable::run)
        assertEquals(listOf("enable", "a", "b", "disable"), order)
    }

    @Test fun settledReportsOnceAfterRetriesWithTheGroupsThatFailed() {
        val loop = Loop()
        var attempts = 0
        val reports = arrayListOf<Set<String>>()
        loop.reload.register("late") { ++attempts >= 3 }
        loop.reload.register("broken") { error("boom") }
        loop.reload.request(setOf("late", "broken"), setOf("key")) { reports += it }
        loop.tick(); loop.tick()
        assertTrue(reports.isEmpty())
        loop.tick()
        assertEquals(listOf(setOf("broken")), reports)
        loop.reload.request(setOf("late"), setOf("key")) { reports += it }
        loop.tick()
        assertEquals(emptySet<String>(), reports.last())
        assertEquals(2, reports.size)
    }

    @Test fun nothingToApplySettlesImmediately() {
        val loop = Loop()
        var report: Set<String>? = null
        loop.reload.request(emptySet(), emptySet()) { report = it }
        assertEquals(emptySet<String>(), report)
        assertTrue(loop.tasks.isEmpty())
    }
}
