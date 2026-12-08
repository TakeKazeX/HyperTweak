package com.takekazex.hypertweak.settings.contract.debug

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class DebugSettingTest {
    private fun rejects(block: () -> Unit) {
        try { block(); fail("Expected rejection") } catch (_: IllegalArgumentException) { } catch (_: IllegalStateException) { }
    }
    @Test fun strictTypesNeverCoerceTextOrFractionalIntegers() {
        val bool = DebugSetting("test", "Boolean", false)
        assertEquals(true, bool.decode(true))
        rejects { bool.decode("true") }
        val int = DebugSetting("test", "Int", 0)
        rejects { int.decode(1.5) }
        rejects { int.decode(Long.MAX_VALUE) }
        val float = DebugSetting("test", "Float", 1f)
        rejects { float.decode(Double.POSITIVE_INFINITY) }
        rejects { float.decode("1.5") }
    }
    @Test fun limitsAndNativeContractsAreCheckedBeforeWriting() {
        val columns = DebugSettingsCatalog.entries.getValue("opened_folder_columns")
        assertEquals(4, columns.decode(4))
        rejects { columns.decode(2) }
        rejects { DebugSetting("text", "String", "").decode("x".repeat(16_385)) }
        rejects { DebugSetting("set", "StringSet", emptySet<String>()).decode(JSONArray(listOf("ok", 3))) }
        rejects { DebugSettingsCatalog.entries.getValue("camera_legendary_moment_mode").decode("bad") }
    }
}
