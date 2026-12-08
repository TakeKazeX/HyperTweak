package com.takekazex.hypertweak.hook.rules.securitycenter.battery

import com.takekazex.hypertweak.util.device.BatteryInfoChannel as Channel
import com.takekazex.hypertweak.hook.rules.securitycenter.battery.BatteryInfoSampler.Query
import com.takekazex.hypertweak.hook.rules.securitycenter.battery.BatteryInfoSampler.Result
import org.junit.Assert.*
import org.junit.Test

class BatteryInfoSamplerTest {
    private class Harness : BatteryInfoSampler.Source {
        var now = 1_000L
        var plugged: Int? = 1
        var active = true
        var afterRead: ((Query) -> Unit)? = null
        val calls = mutableListOf<Query>()
        val responses = mutableMapOf<Query, Result>(Query.Path("battery_num") to Result.Value("0"))
        val sampler = BatteryInfoSampler(this) { now }
        override fun plugged() = plugged
        override fun read(query: Query): Result {
            calls += query
            afterRead?.invoke(query)
            return responses[query] ?: Result.Unsupported
        }
        fun value(query: Query, value: String) { responses[query] = Result.Value(value) }
        fun collect() = sampler.collect { active }
        fun count(query: Query) = calls.count { it == query }
    }

    private fun slave(query: Query) = when (query) {
        is Query.File -> "/fg_slave/" in query.path || "slave_authentic" in query.path
        is Query.Path -> query.key.startsWith("fg2_") || query.key == "slave_authentic" || query.key == "ui_slave_soh"
        is Query.Method, is Query.TypeC -> false
    }

    @Test fun `no demand means no source reads`() {
        val h = Harness()
        assertTrue(h.calls.isEmpty())
        h.active = false
        assertTrue(h.collect().isEmpty())
        assertTrue(h.calls.isEmpty())
    }

    @Test fun `static slow and live fields have independent cache lifetimes`() {
        val h = Harness()
        val design = Query.Path("fg1_design_capacity")
        val soh = Query.Path("fg1_soh")
        val rm = Query.Path("fg1_rm")
        h.value(design, "7500000"); h.value(soh, "96"); h.value(rm, "5000000")
        h.collect()
        h.now += BatteryInfoSampler.LIVE_MS
        h.collect()
        assertEquals(1, h.count(design))
        assertEquals(1, h.count(soh))
        assertEquals(2, h.count(rm))
        h.now += BatteryInfoSampler.SLOW_MS
        h.collect()
        assertEquals(1, h.count(design))
        assertEquals(2, h.count(soh))
        assertEquals(3, h.count(rm))
    }

    @Test fun `HAL timeout cuts off remaining fields and opens a circuit`() {
        val h = Harness()
        h.responses[Query.Path("battery_num")] = Result.TimedOut
        h.collect()
        assertEquals(listOf(Query.File("/sys/class/xm_power/fuelgauge/strategy_fg/battery_num"), Query.Path("battery_num")), h.calls.takeLast(2))
        h.now += 5_000
        h.collect()
        assertEquals(1, h.count(Query.Path("battery_num")))
        h.now += BatteryInfoSampler.RETRY_MS
        h.value(Query.Path("battery_num"), "0")
        assertEquals("0", h.collect()[Channel.SLOT_BATTERY_NUM]?.raw)
        assertTrue(h.count(Query.Path("battery_num")) > 1)
    }

}
