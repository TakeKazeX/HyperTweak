package com.takekazex.hypertweak.hook.base.dex

import org.junit.Assert.*
import org.junit.Test

class DexResolutionTest {
    @Test fun `invalid cached reflection falls back to one scan and only persists valid results`() {
        val resolver = DexResolution(); var scans = 0; var invalid = 0
        var cached = mapOf("target" to "obsolete")
        val result = resolver.resolve("build", false, { cached }, { scans++; mapOf("target" to "valid") },
            { values, _ -> check(values["target"] == "valid"); "resolved" }, { cached = it }, { invalid++ })
        assertEquals("resolved", result)
        assertEquals(1, scans)
        assertEquals(1, invalid)
        assertEquals("valid", cached["target"])
    }

    @Test fun `a cache published by a sibling while waiting for the lock replaces the scan`() {
        var cache: Map<String, String>? = null; var scans = 0; var writes = 0
        val result = DexResolution().resolve("build", false, { cache }, { scans++; mapOf("key" to "own") },
            { values, _ -> values["key"] }, { writes++ }, { throw it },
            exclusive = { block -> cache = mapOf("key" to "sibling"); block() })
        assertEquals("sibling", result)
        assertEquals(0, scans)
        assertEquals(0, writes)
    }

}
