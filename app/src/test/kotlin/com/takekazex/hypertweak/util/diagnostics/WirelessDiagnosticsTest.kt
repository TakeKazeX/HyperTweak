package com.takekazex.hypertweak.util.diagnostics

import org.junit.Assert.*
import org.junit.Test

class WirelessDiagnosticsTest {
    private class Device {
        var uid = "0"
        var cnss = "true"
        var cnssService = "running"
        var tcp = "false"
        var tcpService = "stopped"
        var size = "441344\t/data/vendor/wlan_logs"
        var acceptProperty = true
        var followProperty = true
        var rejectWrite = false
        var rejectCleanup = false
        var queryFailure = false
        var queryCount = 0
        var queryFailsAt = Int.MAX_VALUE
        var transitionAt = Int.MAX_VALUE
        var revertAt = Int.MAX_VALUE
        var now = 0L
        val commands = mutableListOf<String>()
        val saved = mutableListOf<Pair<WirelessLogger, Boolean>>()
        val engine = WirelessDiagnosticsEngine(
            run = { command ->
                commands += command
                when {
                    command == "id -u" -> uid
                    command.startsWith("a=") -> {
                        queryCount++
                        check(!queryFailure && queryCount < queryFailsAt) { "getprop denied" }
                        if (queryCount >= revertAt) cnss = "true"
                        if (queryCount >= transitionAt) cnssService = if (parseWirelessBoolean(cnss) == true) "running" else "stopped"
                        "HT_WIRELESS|$cnss|$cnssService|$tcp|$tcpService|END\n"
                    }
                    command.startsWith("setprop ") -> {
                        check(!rejectWrite) { "SELinux denied setprop" }
                        val parts = command.split(' ')
                        if (acceptProperty) {
                            if (parts[1] == WirelessLogger.CNSS.property) {
                                cnss = parts[2]
                                if (followProperty) cnssService = if (cnss == "true") "running" else "stopped"
                            } else {
                                tcp = parts[2]
                                if (followProperty) tcpService = if (tcp == "true") "running" else "stopped"
                            }
                        }
                        ""
                    }
                    command.contains("rm -rf") -> {
                        check(!rejectCleanup) { "cleanup denied" }
                        size = "0\t/data/vendor/wlan_logs"
                        ""
                    }
                    command.contains("du -sk") -> size
                    else -> error("Unexpected command: $command")
                }
            },
            rememberApplied = { logger, enabled -> saved += logger to enabled },
            nanoTime = { now },
            sleep = { now += it * 1_000_000 }
        )
    }

    @Test fun `property parsing handles vendor booleans without treating absence as false`() {
        listOf("true", "1", "yes", "on", "Y", " TRUE ").forEach { assertEquals(true, parseWirelessBoolean(it)) }
        listOf("false", "0", "no", "off", "N").forEach { assertEquals(false, parseWirelessBoolean(it)) }
        listOf("", "unknown", "stopped", "2").forEach { assertNull(parseWirelessBoolean(it)) }
    }

    @Test fun `successful disable and enable verify service and persist only matching values`() {
        val d = Device()
        assertNull(d.engine.setEnabled(WirelessLogger.CNSS, false).failure)
        assertEquals("stopped", d.cnssService)
        assertNull(d.engine.setEnabled(WirelessLogger.CNSS, true).failure)
        assertEquals("running", d.cnssService)
        assertEquals(listOf(WirelessLogger.CNSS to false, WirelessLogger.CNSS to true), d.saved)
        assertEquals("false", d.tcp)
    }

    @Test fun `cleanup accepts only the literal log directory and rejects traversal or shell payloads`() {
        val script = WirelessLogPath.cleanupScript()
        assertTrue(script.contains("cd -P /data/vendor/wlan_logs"))
        assertTrue(script.contains("[ ! -L /data/vendor ]"))
        assertTrue(script.contains("pwd -P"))
        listOf("/", "/data/vendor", "/data/vendor/wlan_logs/../other", "/data/vendor/wlan_logs/", "", "/data/vendor/wlan_logs;id", "/data/vendor/wlan_logs\n/").forEach {
            assertThrows(IllegalArgumentException::class.java) { WirelessLogPath.cleanupScript(it) }
        }
    }
}
