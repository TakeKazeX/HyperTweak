package com.takekazex.hypertweak.settings.contract

import com.takekazex.hypertweak.BuildConfig
import org.junit.Assert.assertEquals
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
    fun retiredBooleansMoveToTheirCurrentKeys() {
        val config = decode(
            IconConfigMigration.LEGACY_IGNORE_SYS_HIDE to true,
            IconConfigMigration.LEGACY_HIDE_PRIVACY to true,
            IconSettingsKeys.KEY_ICON_HIDE_SIM_AUTO to true,
            IconSettingsKeys.KEY_ICON_STACKED_TYPE_HIDE_WIFI to false,
            "icon_tuner_left_zen" to true
        )
        assertEquals(true, config.slots.ignoreSysHide)
        assertEquals(PrivacyIndicatorPolicy.MODE_CONTROL_CENTER_ONLY, config.controlCenter.privacyIndicatorMode)
        assertEquals(true, config.network.hideNonDefaultSim)
        assertEquals(true, config.value(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_KEEP_ON_WIFI))
        assertEquals(true, config.slots.leftZen)
    }

    @Test
    fun privacyIndicatorModeMigrationRespectsExplicitValueAndNormalizesInvalid() {
        val currentKey = IconSettingsKeys.KEY_ICON_PRIVACY_INDICATOR_MODE
        assertEquals(false, IconConfigMigration.legacyType(IconSettingsKeys.KEY_ICON_HIDE_PRIVACY))
        assertEquals(
            PrivacyIndicatorPolicy.MODE_CONTROL_CENTER_ONLY,
            decode(IconSettingsKeys.KEY_ICON_HIDE_PRIVACY to true).controlCenter.privacyIndicatorMode
        )
        assertEquals(
            PrivacyIndicatorPolicy.MODE_CONTROL_CENTER_ONLY,
            decode(IconConfigMigration.LEGACY_HIDE_PRIVACY to true).controlCenter.privacyIndicatorMode
        )
        assertEquals(
            PrivacyIndicatorPolicy.MODE_DEFAULT,
            decode(IconSettingsKeys.KEY_ICON_HIDE_PRIVACY to true, currentKey to PrivacyIndicatorPolicy.MODE_DEFAULT)
                .controlCenter.privacyIndicatorMode
        )
        assertEquals(
            PrivacyIndicatorPolicy.MODE_STATUS_BAR_ONLY,
            decode(IconSettingsKeys.KEY_ICON_HIDE_PRIVACY to true, currentKey to PrivacyIndicatorPolicy.MODE_STATUS_BAR_ONLY)
                .controlCenter.privacyIndicatorMode
        )
        assertEquals(
            PrivacyIndicatorPolicy.MODE_DEFAULT,
            decode(IconSettingsKeys.KEY_ICON_HIDE_PRIVACY to true, currentKey to 99)
                .controlCenter.privacyIndicatorMode
        )
        assertEquals(
            setOf("com.example.a", "com.example.b"),
            decode(IconSettingsKeys.KEY_ICON_PRIVACY_EXCLUDED_APPS to setOf(" com.example.a ", "", "com.example.b"))
                .controlCenter.privacyExcludedApps
        )
    }

    @Test
    fun panelTransitionRejectsUnknownStylesAndReloadsNothing() {
        val key = IconSettingsKeys.KEY_ICON_PANEL_TRANSITION
        val fade = decode(key to IconSettingsKeys.PANEL_TRANSITION_FADE)
        assertEquals(IconSettingsKeys.PANEL_TRANSITION_FADE, fade.misc.panelTransition)
        assertEquals(0, decode(key to 2).misc.panelTransition)
        assertEquals(emptySet<IndependentIconDomain>(), IconConfigReload.domains(decode(), fade))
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
