package com.takekazex.hypertweak.app.functions

import com.takekazex.hypertweak.settings.contract.MarketSettingsKeys
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys
import com.takekazex.hypertweak.settings.contract.AodSettingsKeys as Aod
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys as Platform
import com.takekazex.hypertweak.settings.contract.debug.DebugSettingsCatalog
import org.junit.Assert.*
import org.junit.Test

class FunctionCatalogTest {
    private val specs = functionSettings.values
    private val empty = emptyMap<String, Any>()
    private fun spec(id: String) = specs.single { it.id == id }

    @Test fun generatedSettingsAreUniqueAndRoundTripThroughStorage() {
        assertEquals(specs.size, specs.distinctBy { it.id }.size)
        for (spec in specs) {
            val value = spec.encode(empty)
            val decoded = requireNotNull(spec.decode(value)) { "${spec.id} cannot decode $value" }
            val edit = requireNotNull(spec.edit(decoded, empty))
            assertEquals(spec.id, value, spec.encode(edit.put))
            for ((key, stored) in edit.put) {
                val type = DebugSettingsCatalog.entries.getValue(key).default!!::class
                assertEquals(key, type, stored::class)
            }
        }
    }

    @Test fun protectedAndPrivateKeysCannotBeEdited() {
        assertFalse(specs.any { it.key.startsWith("package_manager_") || it.key == "record_logs" ||
            it.key == "update_proxy_url" || it.key == "sms_auto_copy_code" || it.descriptor.type == "StringSet" })
    }

    @Test fun editingOneChargingFieldPreservesSiblings() {
        val field = specs.first { it.key == SystemUiSettingsKeys.KEY_LOCKSCREEN_CHARGING_DETAIL_FIELDS }
        val after = field.edit(false, empty)!!.put
        assertEquals("false", field.encode(after))
        for (other in specs.filter { it.key == field.key && it !== field }) assertEquals("true", other.encode(after))
    }

    @Test fun cardEditsPreserveOtherCardsAndRejectUnsupportedShapes() {
        val wifi = specs.single { it.card == "wifi" }
        val bt = specs.single { it.card == "bt" }
        val before = wifi.edit("4x1", empty)!!.put
        val after = bt.edit("1x1", before)!!.put
        assertEquals("4x1", wifi.encode(after))
        assertEquals("1x1", bt.encode(after))
        assertNull(wifi.decode("4x4"))
        assertEquals("system", wifi.encode(wifi.edit(wifi.decode("system")!!, after)!!.put))
    }

    @Test fun exclusiveChoicesAndLegacySwitchesUseOneTransaction() {
        val recents = spec(Platform.KEY_LAUNCHER_RECENTS_HIDE_STATUS_BAR)
        val show = recents.edit(recents.decode("show")!!, empty)!!.put
        assertEquals("show", recents.encode(show))
        val hide = recents.edit(recents.decode("hide")!!, show)!!.put
        assertEquals("hide", recents.encode(hide))
        assertEquals("system", recents.encode(recents.edit(recents.decode("system")!!, hide)!!.put))
        val power = spec(Platform.KEY_POWER_BUTTON_ACTION)
        val old = mapOf(Platform.KEY_POWER_BUTTON_CTS to true)
        assertEquals("circle_to_search", power.encode(old))
        val edit = power.edit(power.decode("system")!!, old)!!
        assertTrue(Platform.KEY_POWER_BUTTON_CTS in edit.remove)
        assertEquals("system", power.encode(edit.put))
    }

    @Test fun powerSelectionDoesNotResurrectDormantSettings() {
        val key = Platform.KEY_KEEP_REFRESH_RATE_IN_POWER_SAVE
        val old = mapOf(Platform.KEY_KEEP_SYSTEM_SOUNDS_IN_POWER_SAVE to true)
        val next = spec(key).edit(true, old)!!.put
        assertTrue(spec(key).active(next))
        assertFalse(spec(Platform.KEY_KEEP_SYSTEM_SOUNDS_IN_POWER_SAVE).active(next))
    }

    @Test fun removingDuoRepairsAnIncompatiblePercentPosition() {
        val position = spec(Aod.KEY_AOD_PERCENT_POSITION)
        assertNull(position.edit(Aod.AOD_PERCENT_POSITION_DUO_CENTER, empty))
        val old = mapOf(Aod.KEY_AOD_DUO_ENABLED to true, Aod.KEY_AOD_PERCENT_POSITION to Aod.AOD_PERCENT_POSITION_DUO_CENTER)
        assertEquals("right", position.encode(spec(Aod.KEY_AOD_DUO_ENABLED).edit(false, old)!!.put))
    }

    @Test fun pageChoicesRoundTripAndDoNotAcceptArbitraryIndices() {
        val page = spec(MarketSettingsKeys.KEY_MARKET_DEFAULT_PAGE)
        val values = mapOf(page.key to page.decode("updates"))
        assertEquals(MarketSettingsKeys.DEFAULT_PAGE_UPDATE, values[page.key])
        assertTrue(page.active(values))
        assertEquals("updates", page.encode(values))
        assertNull(page.decode("3"))
        assertNull(page.decode("false"))
    }

    @Test fun malformedValuesCannotSilentlyDisableOrClampSettings() {
        val duration = spec(SystemUiSettingsKeys.KEY_CC_TILE_MESSAGE_DURATION_MS)
        assertEquals(0, duration.decode("0"))
        assertEquals(5000, duration.decode("5000"))
        for (bad in listOf("-1", "50", "5100", "2147483648", "true")) assertNull(duration.decode(bad))
        val toggle = spec(Aod.KEY_AOD_BATTERY_ICON_VISIBLE)
        assertTrue(toggle.active(emptyMap<String, Any>()))
        assertFalse(toggle.active(mapOf(toggle.key to toggle.decode("false"))))
        assertNull(toggle.decode("off"))
    }

    @Test fun everySmallIntegerChoiceHasLabels() {
        // Real quantities, not choices: a label would only repeat the number.
        val quantities = setOf("opened_folder_columns")
        val unlabelled = specs.filter { spec ->
            val range = Regex("integer (-?\\d+)\\.\\.(\\d+)$").find(spec.format.range) ?: return@filter false
            range.groupValues[2].toInt() - range.groupValues[1].toInt() <= 8 && spec.key !in quantities
        }
        assertEquals(emptyList<String>(), unlabelled.map { it.id })
        for (spec in specs.filter { it.format.type == "choice" }) {
            assertTrue(spec.id, spec.format.options.size >= 2)
            for (option in spec.format.options) assertEquals(spec.id, option.stored, spec.decode(option.token))
        }
    }

    @Test fun followSystemIsNotCalledDisabled() {
        // The power key keeps its native action at 0; "disabled" promised an assistant something else.
        val power = spec(Platform.KEY_POWER_BUTTON_ACTION)
        assertNull(power.decode("disabled"))
        assertEquals(0, power.decode("system"))
    }

    @Test fun requirementsNameRealSettingsAndAcceptedValues() {
        for (spec in specs) for (needed in requirements(spec.key)) {
            assertNotEquals(spec.id, needed.parent)
            val parent = specs.singleOrNull { it.id == needed.parent }
            if (parent == null) assertTrue(needed.parent, needed.parent in DebugSettingsCatalog.entries)
            else for (value in needed.values) assertNotNull("${needed.parent}=$value", parent.decode(value))
        }
        val corner = spec("systemui_control_center_corner_card_dp")
        assertEquals(listOf(SystemUiSettingsKeys.KEY_CC_CORNER_ENABLED), corner.unmet(empty).map { it.parent })
        assertTrue(corner.unmet(mapOf(SystemUiSettingsKeys.KEY_CC_CORNER_ENABLED to true)).isEmpty())
    }
}
