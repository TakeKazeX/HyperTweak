package com.takekazex.hypertweak.hook.base

import org.junit.Assert.*
import org.junit.Test

/** EzHookTool 1.3.1 semantics that the module-owned helpers must keep. */
class HostReflectTest {
    @Suppress("unused")
    open class Base {
        open fun key(): String = "base"
        private fun hidden(): String = "base-private"
        fun pick(value: Any?): String = "base-any"
    }

    @Suppress("unused")
    class Host : Base() {
        override fun key(): String = "host"
        fun pick(value: CharSequence?): String = "host-chars"
        fun pick(value: String?): String = "host-string"
        fun count(value: Int): String = "int"
        fun both(value: String?, other: Any?): String = "string-any"
        fun both(value: Any?, other: String?): String = "any-string"
        fun fails(): Nothing = throw IllegalStateException("host failure")

    }

    private val host = Host()

    @Test fun callPicksTheMostSpecificOverloadAcrossTheHierarchy() {
        assertEquals("host", host.callMethodOrNull("key"))
        assertEquals("host-string", host.callMethodOrNull("pick", "text"))
        assertEquals("host-chars", host.callMethodOrNull("pick", StringBuilder("text")))
        assertEquals("base-any", host.callMethodOrNull("pick", 1))
    }

    @Test fun callBoxesPrimitivesAndRejectsNullForThem() {
        assertEquals("int", host.callMethodOrNull("count", 3))
        assertNull(host.callMethodOrNull("count", null))
    }

}
