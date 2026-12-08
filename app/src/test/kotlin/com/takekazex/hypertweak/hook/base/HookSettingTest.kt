package com.takekazex.hypertweak.hook.base

import org.junit.Assert.*
import org.junit.Test

class HookSettingTest {
    @Test fun callbacksReadPublishedValuesWithoutCallingStorage() {
        val registry = HookSettingRegistry()
        var reads = 0
        var stored = 1
        val snapshot by registry.capture(0) { reads++; stored }
        repeat(1000) { assertEquals(1, snapshot) }
        assertEquals(1, reads)
        stored = 2
        assertEquals(1, snapshot)
        registry.refresh()
        assertEquals(2, snapshot)
        assertEquals(2, reads)
    }

    @Test fun storageReadsDoNotHoldTheRegistryLock() {
        val registry = HookSettingRegistry()
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        try {
            val blocked = pool.submit<HookSetting<Int>> {
                registry.capture(0) { entered.countDown(); check(release.await(5, java.util.concurrent.TimeUnit.SECONDS)); 1 }
            }
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
            val independent = pool.submit<HookSetting<Int>> { registry.capture(0) { 2 } }
            val snapshot by independent.get(1, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(2, snapshot)
            release.countDown()
            blocked.get(5, java.util.concurrent.TimeUnit.SECONDS)
        } finally { release.countDown(); pool.shutdownNow() }
    }

}
