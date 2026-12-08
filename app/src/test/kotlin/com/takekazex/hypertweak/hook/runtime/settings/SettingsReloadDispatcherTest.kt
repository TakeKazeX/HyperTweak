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
}
