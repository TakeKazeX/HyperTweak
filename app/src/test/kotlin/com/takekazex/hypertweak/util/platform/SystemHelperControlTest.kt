package com.takekazex.hypertweak.util.platform

import org.junit.Assert.*
import org.junit.Test

class SystemHelperControlTest {
    @Test
    fun `commands are pinned to the carrier package and current user`() {
        assertEquals("com.mobiletools.systemhelper", SystemHelperPackage.NAME)
        assertEquals("pm disable-user --user 0 com.mobiletools.systemhelper", SystemHelperPackage.command(false, 0))
        assertEquals("pm enable --user 0 com.mobiletools.systemhelper", SystemHelperPackage.command(true, 0))
    }

    private class Device {
        var installed = true
        var enabled = true
        var version = "4.0.0-20260910"
        var root = "0"
        var acceptWrite = true
        var beforeReadback: (() -> Unit)? = null
        val commands = mutableListOf<String>()
        val remembered = mutableListOf<Boolean>()
        val engine = SystemHelperEngine(
            readState = {
                if (!installed) null else SystemHelperPackageState(
                    installed = installed,
                    enabled = enabled,
                    versionName = version
                )
            },
            run = { command ->
                commands += command
                when {
                    command == "id -u" -> root
                    command == SystemHelperPackage.command(false, 0) -> {
                        check(acceptWrite) { "package manager rejected disable" }
                        enabled = false
                        beforeReadback?.invoke()
                        ""
                    }
                    command == SystemHelperPackage.command(true, 0) -> {
                        check(acceptWrite) { "package manager rejected enable" }
                        enabled = true
                        beforeReadback?.invoke()
                        ""
                    }
                    else -> error("Unexpected command: " + command)
                }
            },
            rememberDisabled = { remembered += it }
        )
    }

    @Test
    fun `disable uses the fixed package and verifies readback`() {
        val d = Device()
        val result = d.engine.setEnabled(false)
        assertNull(result.failure)
        assertFalse(result.state!!.enabled)
        assertEquals(listOf(SystemHelperPackage.command(false, 0)), d.commands.filter { it != "id -u" })
        assertEquals(listOf(true), d.remembered)
    }

    @Test
    fun `reconcile disables an enabled target after an OTA`() {
        val d = Device()
        val result = d.engine.reconcile(true)
        assertNull(result.failure)
        assertFalse(result.state!!.enabled)
        assertEquals(SystemHelperPackage.command(false, 0), d.commands.filter { it != "id -u" }.single())
        assertEquals(listOf(true), d.remembered)
    }

}
