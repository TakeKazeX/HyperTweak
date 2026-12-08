package com.takekazex.hypertweak.util.logging

import org.junit.Assert.*
import org.junit.Test

class LsposedLogReaderTest {
    private fun read(script: String, timeout: Long = 3000) = LsposedLogReader.read(timeout) {
        ProcessBuilder("sh", "-c", script).redirectErrorStream(true).start()
    }

    @Test fun `root wrapper exit zero alone is not proof of file access`() {
        assertEquals(LsposedLogReader.Status.ROOT_UNAVAILABLE, read("echo denied; exit 0").status)
    }
    @Test fun `a child holding stdout open cannot hold the caller beyond its deadline`() {
        val start = System.nanoTime()
        val result = read("sleep 0.5", timeout = 100)
        assertEquals(LsposedLogReader.Status.TIMED_OUT, result.status)
        assertTrue((System.nanoTime() - start) / 1_000_000 < 1500)
    }
}
