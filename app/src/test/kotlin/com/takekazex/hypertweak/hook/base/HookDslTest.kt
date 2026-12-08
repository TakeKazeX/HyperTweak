package com.takekazex.hypertweak.hook.base

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Executable
import org.junit.Assert.*
import org.junit.Test

/** The module DSL must keep the EzHookTool 1.3.1 chain contract that every hooker was written against. */
class HookDslTest {
    private class Target { fun join(a: String, b: String) = a + b }
    private val method: Executable = Target::class.java.getDeclaredMethod("join", String::class.java, String::class.java)

    /** Records how the original was invoked; [original] computes it from the arguments it received. */
    private inner class FakeChain(
        private val receiver: Any?,
        private val arguments: List<Any?>,
        private val original: (Any?, List<Any?>) -> Any? = { _, args -> args.joinToString("") },
    ) : XposedInterface.Chain {
        val calls = ArrayList<Pair<Any?, List<Any?>>>()
        var argsRead = 0
        override fun getExecutable() = method
        override fun getThisObject() = receiver
        override fun getArgs(): List<Any?> { argsRead++; return arguments }
        override fun getArg(index: Int): Any? = arguments[index]
        private fun run(target: Any?, args: List<Any?>): Any? { calls += target to args; return original(target, args) }
        override fun proceed() = run(receiver, arguments)
        override fun proceed(args: Array<out Any?>) = run(receiver, args.toList())
        override fun proceedWith(thisObject: Any) = run(thisObject, arguments)
        override fun proceedWith(thisObject: Any, args: Array<out Any?>) = run(thisObject, args.toList())
    }

    private fun hooker(block: HookFactory.() -> Unit) = HookFactory(method).apply { id("test"); block() }.buildHooker("HookDslTest")

    @Test fun beforeResultSkipsOriginalAndLaterBeforesButNotAfters() {
        val chain = FakeChain("r", listOf("a", "b"))
        val order = ArrayList<String>()
        val result = hooker {
            before { order += "b1"; it.result = "set" }
            before { order += "b2" }
            after { order += "a1" }
            after { order += "a2"; assertTrue(it.isSkipped) }
        }.intercept(chain)
        assertEquals("set", result)
        // After callbacks run in reverse registration order.
        assertEquals(listOf("b1", "a2", "a1"), order)
        assertTrue(chain.calls.isEmpty())
    }

    @Test fun afterResultDoesNotSkipAndReplacesTheReturnValue() {
        val chain = FakeChain("r", listOf("a", "b"))
        assertEquals("AB", hooker { after { it.result = (it.result as String).uppercase() } }.intercept(chain))
        assertEquals(1, chain.calls.size)
    }

    @Test fun originalExceptionReachesAftersAndThenTheCaller() {
        val boom = IllegalStateException("original")
        val chain = FakeChain("r", listOf("a", "b")) { _, _ -> throw boom }
        var seen: Throwable? = null
        val thrown = runCatching { hooker { after { seen = it.throwable } }.intercept(chain) }.exceptionOrNull()
        assertSame(boom, seen)
        assertSame(boom, thrown)
    }

    @Test fun failingBeforeFallsBackToTheUnmodifiedOriginal() {
        val chain = FakeChain("r", listOf("a", "b"))
        val result = hooker { before { it.args[0] = "x"; error("callback") } }.intercept(chain)
        assertEquals("ab", result)
        assertEquals(listOf("r" to listOf("a", "b")), chain.calls)
    }

}
