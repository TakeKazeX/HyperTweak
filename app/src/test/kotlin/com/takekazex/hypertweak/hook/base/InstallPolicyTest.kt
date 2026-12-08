package com.takekazex.hypertweak.hook.base

import io.github.libxposed.api.XposedInterface
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Executable

/**
 * Verifies the presence-deciding switch contract on [BaseHooker].
 *
 * These are the rules that let an untouched feature cost nothing: with [InstallPolicy.WHEN_ENABLED]
 * the hooker is not installed while its switch is off, and turning the switch on installs it from
 * the already-warmed cache instead of triggering a scan.
 */
class InstallPolicyTest {
    private class Host { fun event() {} }

    private class Handle(private val removed: () -> Unit) : XposedInterface.HookHandle {
        override fun getId(): String = "install-policy-test"
        override fun getExecutable(): Executable = Host::class.java.getDeclaredMethod("event")
        override fun unhook() = removed()
        override fun replaceHook(hooker: XposedInterface.Hooker): XposedInterface.HookHandle = error("unused")
    }

    private class Gated(initial: Boolean) : DynamicHooker() {
        var enabled = initial
        var hookCalls = 0
        var unhookCalls = 0
        override val installPolicy = InstallPolicy.WHEN_ENABLED
        override fun isFeatureEnabled(): Boolean = enabled
        override fun onHook() {
            hookCalls++
            adoptManagedHookHandle(Handle { unhookCalls++ })
        }
    }

    @Test fun `turning the switch on installs without any other trigger`() {
        val hooker = Gated(initial = false)
        hooker.updateParentState(true)
        assertEquals(0, hooker.hookCalls)

        hooker.enabled = true
        hooker.refreshFeatureState()

        assertEquals("enabling must install immediately", 1, hooker.hookCalls)
    }

    @Test fun `turning the switch off removes the hook`() {
        val hooker = Gated(initial = true)
        hooker.updateParentState(true)
        assertEquals(1, hooker.hookCalls)

        hooker.enabled = false
        hooker.refreshFeatureState()

        assertEquals("disabling must restore native behavior", 1, hooker.unhookCalls)
        assertEquals("the managed handles must be released", 0, hooker.collectManagedHookHandles().size)
    }

    @Test fun `a gated hooker still honors its parent generation`() {
        val hooker = Gated(initial = true)
        hooker.updateParentState(false)

        assertEquals("a disabled parent must not install", 0, hooker.hookCalls)
    }

    private class Lifecycle(initial: Boolean) : DynamicHooker() {
        var enabled = initial
        var hookCalls = 0
        var restores = 0
        var recoveries = 0
        var installedInGeneration: Int by generationState { 0 }
        override val installPolicy = InstallPolicy.WHEN_ENABLED
        override fun isFeatureEnabled(): Boolean = enabled
        override fun onHook() {
            hookCalls++
            installedInGeneration++
            adoptManagedHookHandle(Handle {})
        }
        override fun onPrepareHotReload() { restores++ }
        override fun recoverHotReloadHosts() { recoveries++ }
    }

    @Test fun `turning a gated parent off retires its always-installed children`() {
        var childUnhooks = 0
        var childRestores = 0
        val child = object : StaticHooker() {
            override fun onHook() { adoptManagedHookHandle(Handle { childUnhooks++ }) }
            override fun onPrepareHotReload() { childRestores++ }
        }
        val parent = Lifecycle(initial = true)
        parent.updateParentState(true)
        @Suppress("UNCHECKED_CAST")
        (BaseHooker::class.java.getDeclaredField("childHookers").apply { isAccessible = true }
            .get(parent) as MutableSet<BaseHooker>).add(child)
        child.updateParentState(true)
        parent.enabled = false
        parent.refreshFeatureState()
        assertEquals("a static child must not outlive its gated parent", 1, childUnhooks)
        assertEquals(1, childRestores)
        assertEquals(false, child.isHooked)
    }
}
