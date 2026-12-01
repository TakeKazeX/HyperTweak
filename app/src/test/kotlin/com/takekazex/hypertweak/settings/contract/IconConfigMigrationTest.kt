package com.takekazex.hypertweak.settings.contract

import com.takekazex.hypertweak.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IconConfigMigrationTest {
    private fun decode(vararg stored: Pair<String, Any>): IconConfig = IconConfigDecoder.decode(mapOf(*stored)::get)

    @Test
    fun carrierNameSwitchMigratesToBothWhileExplicitDropdownIncludingDefaultWins() {
        val old = IconConfigMigration.LEGACY_CC_HIDE_CARRIER_NAME
        val key = IconSettingsKeys.KEY_ICON_CC_CARRIER_HIDING
        assertEquals(false, IconConfigMigration.legacyType(old))
        assertEquals(3, decode(old to true).controlCenter.carrierHiding)
        assertEquals(0, decode(old to false).controlCenter.carrierHiding)
        assertEquals(0, decode().controlCenter.carrierHiding)
        for (mode in 0..3) assertEquals(mode, decode(old to true, key to mode).controlCenter.carrierHiding)
        for (invalid in listOf(-1, 4, Int.MAX_VALUE))
            assertEquals(0, decode(old to true, key to invalid).controlCenter.carrierHiding)
    }

    @Test
    fun retiredStyleSwitchesSelectTheSignalStyleAndDuoWins() {
        assertEquals(SignalStyle.STACKED, decode(LEGACY_STACKED to true).signalStyle)
        assertEquals(SignalStyle.STACKED, decode(IconSettingsKeys.KEY_ICON_STACKED_ENABLED to true).signalStyle)
        assertEquals(
            SignalStyle.DUO,
            decode(IconSettingsKeys.KEY_ICON_DUO_ENABLED to true, LEGACY_STACKED to true).signalStyle
        )
    }

    @Test
    fun anExplicitCurrentValueWinsEvenWhenItIsTheDefault() {
        val config = decode(
            IconSettingsKeys.KEY_ICON_SIGNAL_STYLE to SignalStyle.NORMAL.ordinal,
            IconSettingsKeys.KEY_ICON_DUO_ENABLED to true,
            IconSettingsKeys.KEY_ICON_HIDE_PRIVACY to false,
            IconConfigMigration.LEGACY_HIDE_PRIVACY to true,
            SystemUiSettingsKeys.KEY_CC_BATTERY_PERCENT_STYLE to 0,
            SystemUiSettingsKeys.KEY_CC_BATTERY_PERCENT_LEFT to true
        )
        assertEquals(SignalStyle.NORMAL, config.signalStyle)
        assertEquals(false, config.slots.hidePrivacy)
        assertEquals(0, config.controlCenter.batteryPercentStyle)
    }

    @Test
    fun retiredBooleansMoveToTheirCurrentKeys() {
        val config = decode(
            IconConfigMigration.LEGACY_IGNORE_SYS_HIDE to true,
            IconConfigMigration.LEGACY_HIDE_PRIVACY to true,
            IconSettingsKeys.KEY_ICON_HIDE_SIM_AUTO to true,
            IconSettingsKeys.KEY_ICON_STACKED_TYPE_HIDE_WIFI to false,
            "icon_tuner_left_zen" to true
        )
        assertEquals(true, config.slots.ignoreSysHide)
        assertEquals(true, config.slots.hidePrivacy)
        assertEquals(true, config.network.hideNonDefaultSim)
        assertEquals(true, config.value(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_KEEP_ON_WIFI))
        assertEquals(true, config.slots.leftZen)
    }

    @Test
    fun retiredSwitchesBecomeDropdownValues() {
        val config = decode(
            IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_SINGLE_SWAP to true,
            IconSettingsKeys.KEY_ICON_HIDE_WIFI_TYPE to true,
            SystemUiSettingsKeys.KEY_CC_BATTERY_PERCENT_OUTSIDE to true,
            IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_SMALL_ROAM to true,
            IconConfigMigration.LEGACY_STACKED_SVG_STYLE to 3,
            IconSettingsPreferencePolicy.LEGACY_LEFT_CONTAINER to true
        )
        assertEquals(IconSettingsPreferencePolicy.TYPE_ORDER_RIGHT, config.value(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_ORDER))
        assertEquals(1, config.value(IconSettingsKeys.KEY_ICON_WIFI_STANDARD_MODE))
        assertEquals(CcBatteryPercentStyle.OUTSIDE_TRAILING.ordinal, config.controlCenter.batteryPercentStyle)
        assertEquals(2, config.cellular.cellularRoamMode)
        assertEquals(SignalArtworkStyle.IOS27.storedValue, config.value(IconSettingsKeys.KEY_ICON_STACKED_SIGNAL_STYLE))
        assertEquals(IconTunerContract.LEFT_MODE_HOME, config.slots.int(IconTunerContract.KEY_LEFT_MODE))
        assertEquals(
            CcBatteryPercentStyle.OUTSIDE_LEADING.ordinal,
            decode(SystemUiSettingsKeys.KEY_CC_BATTERY_PERCENT_LEFT to true).controlCenter.batteryPercentStyle
        )
        assertEquals(3, decode(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_ROAM_GLOBAL to true).cellular.cellularRoamMode)
    }

    @Test
    fun slotModesReadOlderHostNamesAndTheRetiredHiddenList() {
        val config = decode(
            IconSettingsPreferencePolicy.slotKey("location") to IconSlotMode.HIDE_EVERYWHERE.value,
            IconSettingsPreferencePolicy.slotKey("wifi") to IconSlotMode.STATUS_BAR_ONLY.value,
            IconSettingsPreferencePolicy.LEGACY_EXTRA_BLOCKED to "mute"
        )
        assertEquals(IconSlotMode.HIDE_EVERYWHERE, IconSlotPolicy.modeFor("gps", config.slots.slotModes))
        assertEquals(IconSlotMode.STATUS_BAR_ONLY, IconSlotPolicy.modeFor("demo_wifi", config.slots.slotModes))
        assertEquals(IconSlotMode.HIDE_EVERYWHERE, IconSlotPolicy.modeFor("mute", config.slots.slotModes))

        val explicit = decode(
            IconSettingsPreferencePolicy.slotKey("gps") to IconSlotMode.FOLLOW_SYSTEM.value,
            IconSettingsPreferencePolicy.slotKey("location") to IconSlotMode.HIDE_EVERYWHERE.value
        )
        assertEquals(IconSlotMode.FOLLOW_SYSTEM, IconSlotPolicy.modeFor("gps", explicit.slots.slotModes))
    }

    @Test
    fun independentStackedSlotRetainsSavedModePositionAndRow() {
        val current = IconSlotPolicy.SLOT_STACKED_SIGNAL
        val legacy = IconSlotPolicy.LEGACY_STACKED_SIGNAL
        val config = decode(
            IconSettingsPreferencePolicy.slotKey(legacy) to IconSlotMode.CONTROL_CENTER_ONLY.value,
            IconTunerContract.KEY_POSITION_VALUES to setOf("3:$legacy", "2:wifi"),
            SystemUiSettingsKeys.KEY_CC_ICON_ROW_OVERRIDES to setOf("2:$legacy"),
            IconSettingsPreferencePolicy.LEGACY_EXTRA_BLOCKED to legacy
        )
        assertEquals(IconSlotMode.CONTROL_CENTER_ONLY, IconSlotPolicy.modeFor(current, config.slots.slotModes))
        assertEquals(setOf("3:$current", "2:wifi"), config.value(IconTunerContract.KEY_POSITION_VALUES))
        assertEquals(setOf("2:$current"), config.value(SystemUiSettingsKeys.KEY_CC_ICON_ROW_OVERRIDES))
        assertEquals(current, config.value(IconSettingsKeys.KEY_ICON_EXT_BLOCKED))
    }

    @Test
    fun explicitIndependentSlotSettingsWinOverSharedNames() {
        val current = IconSlotPolicy.SLOT_STACKED_SIGNAL
        val legacy = IconSlotPolicy.LEGACY_STACKED_SIGNAL
        val config = decode(
            IconSettingsPreferencePolicy.slotKey(current) to IconSlotMode.FOLLOW_SYSTEM.value,
            IconSettingsPreferencePolicy.slotKey(legacy) to IconSlotMode.HIDE_EVERYWHERE.value,
            IconTunerContract.KEY_POSITION_VALUES to setOf("1:$legacy", "4:$current", legacy),
            SystemUiSettingsKeys.KEY_CC_ICON_ROW_OVERRIDES to setOf("2:$legacy", "1:$current"),
            IconSettingsKeys.KEY_ICON_EXT_BLOCKED to legacy
        )
        assertEquals(IconSlotMode.FOLLOW_SYSTEM, IconSlotPolicy.modeFor(current, config.slots.slotModes))
        assertEquals(setOf("4:$current", legacy), config.value(IconTunerContract.KEY_POSITION_VALUES))
        assertEquals(setOf("1:$current"), config.value(SystemUiSettingsKeys.KEY_CC_ICON_ROW_OVERRIDES))
        assertEquals(current, config.value(IconSettingsKeys.KEY_ICON_EXT_BLOCKED))
        assertFalse(legacy in IconSlotPolicy.moduleSlots)
        assertTrue(current in IconSlotPolicy.moduleSlots)
    }

    @Test
    fun retiredKeysStopMigratingAfterTheAgreedRelease() {
        fun parts(version: String) = version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val current = parts(BuildConfig.VERSION_NAME)
        val last = parts(IconConfigMigration.LAST_MIGRATING_VERSION)
        val order = current.zip(last).map { (a, b) -> a.compareTo(b) }.firstOrNull { it != 0 } ?: 0
        assertTrue(
            "Version ${BuildConfig.VERSION_NAME} is past ${IconConfigMigration.LAST_MIGRATING_VERSION}: " +
                "delete IconConfigMigration and these tests",
            order <= 0
        )
    }

    private companion object {
        const val LEGACY_STACKED = IconConfigMigration.LEGACY_STACKED_ENABLED
    }
}
