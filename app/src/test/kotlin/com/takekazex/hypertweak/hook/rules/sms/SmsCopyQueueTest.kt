package com.takekazex.hypertweak.hook.rules.sms

import org.junit.Assert.*
import org.junit.Test

class SmsCopyQueueTest {
    private fun queue() = SmsCopyQueue().apply { enable(true) }
    private fun SmsCopyQueue.receive(id: Long, code: String, time: Long = 100L): Boolean =
        begin(id, time, time + 1_000)?.let { offer(it, code, time) } ?: false

    @Test fun `same message is copied once but distinct messages may carry the same code`() {
        val queue = queue()
        assertTrue(queue.receive(1, "123456"))
        val first = queue.peek(101)!!
        assertEquals("123456", queue.take(first, 101, null))
        assertNull(queue.take(first, 102, null))
        assertFalse(queue.receive(1, "123456", 103))
        assertTrue(queue.receive(2, "123456", 104))
    }

    @Test fun `a late recognition cannot replace a newer code`() {
        val queue = queue()
        val old = queue.begin(1, 100, 1_100)!!
        val recent = queue.begin(2, 101, 1_101)!!
        assertTrue(queue.offer(recent, "222222", 102))
        assertFalse(queue.offer(old, "111111", 103))
        assertEquals("222222", queue.peek(104)?.code)
    }

}
