package com.takekazex.hypertweak.hook.rules.system

import org.junit.Assert.*
import org.junit.Test

class PowerSaveReconcilerTest {
    private class Backend : PowerSaveReconciler.Backend {
        var state = PowerSaveReconciler.State(true, true)
        var readFailures = 0
        var nativeFailure = false
        var clears = 0
        val requests = mutableListOf<PowerSaveReconciler.Target>()
        override fun read(userId: Int): PowerSaveReconciler.State {
            if (readFailures-- > 0) error("provider not ready")
            return state
        }
        override fun requestNative(target: PowerSaveReconciler.Target) {
            if (nativeFailure) error("provider unavailable")
            requests += target
        }
        override fun clearFramework(): Boolean { clears++; return true }
    }
    private val off = PowerSaveReconciler.Target(0, false)
    private val on = PowerSaveReconciler.Target(0, true)
    private fun controller(backend: Backend) = PowerSaveReconciler(backend) { _, _ -> }

    @Test fun `100 percent plugged in dispatches native exit and confirms only after state changes`() {
        val backend = Backend()
        val c = controller(backend)
        assertEquals(false, BatteryAutoPowerSavePolicy.target(false, 20, true, true, 100, true))
        c.aim(off, force = true)
        assertTrue(c.step(0) is PowerSaveReconciler.Result.Waiting)
        assertEquals(listOf(off), backend.requests)
        assertEquals(1, backend.clears)
        // A successful Boolean return is not an acknowledgement: both observations still on.
        assertTrue(c.step(100) is PowerSaveReconciler.Result.Waiting)
        backend.state = PowerSaveReconciler.State(false, false)
        val confirmed = c.step(250) as PowerSaveReconciler.Result.Confirmed
        assertTrue(confirmed.changed)
        assertFalse(c.pending)
        assertFalse((c.step(500) as PowerSaveReconciler.Result.Confirmed).changed)
    }

    @Test fun `quick unplug at low battery supersedes a queued exit despite stale enabled flag`() {
        val backend = Backend()
        val c = controller(backend)
        c.aim(off)
        c.step(0) // exit queued, native flag still says on
        assertEquals(true, BatteryAutoPowerSavePolicy.target(true, 20, false, true, 10))
        c.aim(on)
        assertTrue(c.step(10) is PowerSaveReconciler.Result.Waiting)
        assertEquals(listOf(off, on), backend.requests)
        assertEquals(1, backend.clears)
    }

}
