package com.takekazex.hypertweak.util.platform

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class NativeRootCommandTest {
    @Test fun `root grant or pipe timeout retires the exact process`() {
        val process = ProcessBuilder("sh", "-c", "exec sleep 30").start()
        assertThrows(TimeoutException::class.java) {
            NativeRootCommand.run("unused", timeoutMs = 250, start = { process })
        }
        assertTrue(process.waitFor(2, TimeUnit.SECONDS)); assertFalse(process.isAlive)
    }
    @Test fun `quoted paths cannot evaluate shell substitutions or newline commands`() {
        val value = "odd'\n${'$'}(printf bad)`printf bad`"
        val process = ProcessBuilder("sh", "-c", "printf %s " + NativeRootCommand.quote(value)).start()
        assertEquals(value, NativeRootCommand.run("unused", start = { process }).toString(Charsets.UTF_8))
    }
}
