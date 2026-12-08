package com.takekazex.hypertweak.util

import com.takekazex.hypertweak.util.logging.LogCodec
import com.takekazex.hypertweak.util.logging.LogRecord
import com.takekazex.hypertweak.util.logging.LogRepeatLimiter
import com.takekazex.hypertweak.util.logging.LsposedLogParser
import org.junit.Assert.*
import org.junit.Test

class LoggingTest {
    private fun record(level: String = "W", stack: String = "boom") = LogRecord(
        "2026-10-03 11:05:36.350", level, "3519", "Feature", "FAILED", "operation failed",
        stack, "system", "LSPosed"
    )
    private fun head(module: String = "com.takekazex.hypertweak", id: String = "id", part: String = "0",
                     text: String = "Feature: operation failed", level: String = "E") =
        "[ 2026-10-03T11:05:36.350     1000:  3519:  4851 $level/LSPosedFramework ] (system)[$module,HyperTweak,$id,$part,1] $text"

    @Test fun `wire format round trips paths newlines separators and provenance`() {
        val r = record().copy(message = "C:\\new\\file\nnext\r\u001f", stack = "at first\nCaused by: boom")
        assertEquals(r.copy(message = r.message.replace("\u001f", " ")), LogCodec.decode(LogCodec.encode(r)))
    }
    @Test fun `tail preserves complete records and bounds a huge single record`() {
        assertEquals("third", LogCodec.boundedTail("first\nsecond\nthird", 7))
        assertEquals("", LogCodec.boundedTail("a".repeat(30), 5))
    }
    @Test fun `split framework message joins by message identity`() {
        val records = LsposedLogParser.parse(sequenceOf(head(), "Exception: boom",
            head(part = "1", text = "\tat host.Second.run(Second.java:2)"),
            head(id = "different", part = "1", text = "\tat unrelated.Frame.run(Unknown.java:3)")))
        assertEquals(1, records.size)
        assertTrue(records.single().stack.contains("host.Second"))
        assertFalse(records.single().stack.contains("unrelated"))
    }
    @Test fun `repeats retain first failure and report exact additional count`() {
        val limiter = LogRepeatLimiter(windowMs = 100)
        assertTrue(limiter.accept(record(), 0))
        repeat(9) { assertFalse(limiter.accept(record(), 1)) }
        assertTrue(limiter.drain(99).isEmpty())
        val summary = limiter.drain(100).single()
        assertTrue(summary.message.contains("count=9")); assertEquals("W", summary.level)
        assertEquals("REPEATED", summary.event); assertEquals("", summary.stack)
        assertTrue(limiter.accept(record(), 101))
    }
}
