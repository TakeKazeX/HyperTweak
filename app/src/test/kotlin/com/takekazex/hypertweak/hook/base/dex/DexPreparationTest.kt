package com.takekazex.hypertweak.hook.base.dex

import org.junit.Assert.*
import org.junit.Test

class DexPreparationTest {
    private class Queue {
        val tasks = ArrayDeque<() -> Unit>()
        fun post(task: () -> Unit) { tasks.add(task) }
        fun run() { tasks.removeFirst()() }
    }

    @Test fun `resolution is deferred and publishes separately without duplicate pending work`() {
        val worker = Queue(); val main = Queue()
        val task = DexPreparation(worker::post, main::post) { throw it }
        var scans = 0; var installed = 0
        repeat(3) { task.schedule({ ++scans }) { installed = it } }
        assertEquals(0, scans)
        worker.run()
        assertEquals(1, scans)
        assertEquals(0, installed)
        task.schedule({ ++scans }) { installed = it }
        assertTrue(worker.tasks.isEmpty())
        main.run()
        assertEquals(1, installed)
    }

    @Test fun `retirement during scan cannot publish or clear a newer pending generation`() {
        val worker = Queue(); val main = Queue()
        val task = DexPreparation(worker::post, main::post) { throw it }
        var installed = 0
        task.schedule({
            task.cancel()
            task.schedule({ 2 }) { installed = it }
            1
        }) { fail("stale publication") }
        worker.run()
        task.schedule({ fail("new generation is still pending"); 3 }) {}
        assertEquals(1, worker.tasks.size)
        worker.run(); main.run()
        assertEquals(2, installed)
    }

}
