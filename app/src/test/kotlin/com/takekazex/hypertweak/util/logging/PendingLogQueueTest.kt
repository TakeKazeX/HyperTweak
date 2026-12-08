package com.takekazex.hypertweak.util.logging

import org.junit.Assert.*
import org.junit.Test

class PendingLogQueueTest {
    @Test fun `debug storm cannot evict an earlier warning or error`() {
        val queue = PendingLogQueue<String>(capacity = 2)
        queue.offer("W", "warning", 10)
        queue.offer("E", "exception with stack", 100)
        repeat(1000) { queue.offer("D", "debug-$it", 10) }
        val batch = queue.drain()
        assertEquals(listOf("exception with stack", "warning", "debug-998", "debug-999"), batch.values)
        assertEquals(mapOf("D" to 998L), batch.dropped)
    }

    @Test fun `each severity has a bounded ring and losses remain attributable`() {
        val queue = PendingLogQueue<String>(capacity = 2)
        for (level in listOf("D", "I", "W", "E")) {
            repeat(4) { queue.offer(level, "$level$it", 1) }
        }
        val batch = queue.drain()
        assertEquals(listOf("E2", "E3", "W2", "W3", "I2", "I3", "D2", "D3"), batch.values)
        assertEquals(mapOf("E" to 2L, "W" to 2L, "I" to 2L, "D" to 2L), batch.dropped)
        assertTrue(queue.drain().values.isEmpty())
        assertTrue(queue.drain().dropped.isEmpty())
    }

}
