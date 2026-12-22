package com.takekazex.hypertweak.app.functions

import com.takekazex.hypertweak.hook.preferences.PowerSavePrefs
import com.takekazex.hypertweak.settings.contract.AodSettingsKeys as Aod
import com.takekazex.hypertweak.settings.contract.AppSettingsKeys as App
import com.takekazex.hypertweak.settings.contract.BackGestureKeys as Back
import com.takekazex.hypertweak.settings.contract.CameraLegendaryMomentMode
import com.takekazex.hypertweak.settings.contract.CameraSettingsKeys as Camera
import com.takekazex.hypertweak.settings.contract.ControlCenterSizes
import com.takekazex.hypertweak.settings.contract.IconConfigMigration
import com.takekazex.hypertweak.settings.contract.NotificationIconLevel
import com.takekazex.hypertweak.settings.contract.PlatformSettingsKeys as Platform
import com.takekazex.hypertweak.settings.contract.PowerSaveOverrideSelection
import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys as Ui
import com.takekazex.hypertweak.settings.contract.debug.DebugSetting
import com.takekazex.hypertweak.ui.page.systemui.controlcenter.CornerKind
import com.takekazex.hypertweak.ui.page.systemui.controlcenter.readCornerLayout

internal data class FunctionEdit(val put: Map<String, Any>, val remove: Set<String> = emptySet())

internal class SettingSpec(val descriptor: DebugSetting, val bit: Int?, val format: FunctionValues, val card: String? = null) {
    val key = descriptor.key
    val id = when {
        bit != null -> "$key.$bit"
        card != null -> "$key.$card"
        else -> key
    }
    fun decode(value: String) = format.decode(value)

    private fun read(values: Map<String, *>): Any {
        val stored = IconConfigMigration.reader(values::get)(key)
        val raw = stored ?: requireNotNull(descriptor.default)
        if (bit != null) return (raw as Int) and bit != 0
        if (card != null) return ControlCenterSizes.parseCardSizes(raw as String)[card]?.token.orEmpty()
        return when (key) {
            Platform.KEY_FLOATING_BAR_STYLE -> when {
                values[Platform.KEY_USE_FLOATING_BOTTOM_BAR] != true -> 0
                raw == 1 -> 2
                values[App.KEY_APP_UI_STYLE] == 0 -> 1
                else -> 0
            }
            Back.KEY_BACK_GESTURE_HYPEROS_INDICATOR -> when {
                raw != true -> 0
                values[Back.KEY_BACK_GESTURE_INDICATOR_BLUR] == true -> 2
                else -> 1
            }
            Back.KEY_BACK_GESTURE_HYPEROS_HAPTICS -> when {
                values[Back.KEY_BACK_GESTURE_HAPTICS_DISABLED] == true -> 2
                raw == true -> 1
                else -> 0
            }
            Platform.KEY_LAUNCHER_RECENTS_HIDE_STATUS_BAR -> when {
                raw == true -> 2
                values[Back.KEY_RECENTS_SHOW_STATUS_BAR] == true -> 1
                else -> 0
            }
            in PowerSavePrefs.featureKeys -> values[Platform.KEY_POWER_SAVE_OVERRIDE_MASTER] == true && raw == true
            Camera.KEY_CAMERA_LEGENDARY_MOMENT_MODE -> CameraLegendaryMomentMode.resolve(
                stored as String?, values[Camera.KEY_CAMERA_LEGENDARY_MOMENT] as Boolean?)
            Platform.KEY_POWER_BUTTON_ACTION -> stored ?: if (values[Platform.KEY_POWER_BUTTON_CTS] == true) 1 else 0
            Platform.KEY_NATIVE_FILE_PICKER, Platform.KEY_NATIVE_PHOTO_PICKER -> stored ?: (values[Platform.KEY_NATIVE_PICKER] == true)
            Ui.KEY_HIDE_FINGERPRINT_LOCKSCREEN, Ui.KEY_HIDE_FINGERPRINT_AOD,
            Ui.KEY_HIDE_FINGERPRINT_APP_AUTH -> stored ?: (values[Ui.KEY_HIDE_FINGERPRINT] == true)
            Ui.KEY_MEDIA_CARD_CAROUSEL_STYLE -> if (raw as Int in 0..2) raw else if (values[Ui.KEY_MEDIA_CARD_SWIPE] == true) 1 else 0
            Ui.KEY_SLIDER_DISPLAY_MODE -> stored ?: if (values[Ui.KEY_SLIDER_SHOW_PERCENTAGE] == true) 3 else 0
            Ui.KEY_NOTIFICATION_ICON_FILTER_MODE -> NotificationIconLevel.normalize(raw as Int)
            Platform.KEY_SECURITY_CENTER_LOW_BATTERY_MODE -> stored ?:
                if (values[Platform.KEY_SECURITY_CENTER_HIDE_LOW_BATTERY_WARNING] == true) Platform.SECURITY_CENTER_LOW_BATTERY_SILENT else raw
            App.KEY_APP_BLUR_MODE -> stored ?: App.defaultAppBlurMode(values[App.KEY_APP_UI_STYLE] as? Int ?: App.DEFAULT_APP_UI_STYLE)
            else -> raw
        }
    }

    fun active(values: Map<String, *>): Boolean {
        val value = read(values)
        return if (value is Boolean) value else value != read(emptyMap<String, Any>())
    }

    fun encode(values: Map<String, *>): String = format.encode(read(values))

    /** Derived keys and the selected value commit together against the inspected revision. */
    fun edit(value: Any, values: Map<String, *>): FunctionEdit? {
        if (card != null) {
            val updated = ControlCenterSizes.withCardSize(values[key] as String?, card, ControlCenterSizes.parse(value as String))
            return FunctionEdit(mapOf(key to updated))
        }
        CornerKind.entries.firstOrNull { it.key == key }?.let { kind ->
            val layout = readCornerLayout(values[Ui.KEY_CC_RESIZE_ENABLED] == true) { (values[it] as String?).orEmpty() }
            val radius = value as Float
            if (radius > layout.limitDp(kind)) return null
            return FunctionEdit(mapOf(key to kind.storedDp(radius)))
        }
        if (bit != null) {
            val mask = (values[key] ?: descriptor.default) as Int
            return FunctionEdit(mapOf(key to if (value == true) mask or bit else mask and bit.inv()))
        }
        val change = mapOf(key to value)
        return when (key) {
            Platform.KEY_FLOATING_BAR_STYLE -> {
                if (value == 1 && values[App.KEY_APP_UI_STYLE] != 0) return null
                FunctionEdit(mapOf(key to (if (value == 2) 1 else 0), Platform.KEY_USE_FLOATING_BOTTOM_BAR to (value != 0)))
            }
            Back.KEY_BACK_GESTURE_HYPEROS_INDICATOR -> FunctionEdit(mapOf(
                key to (value != 0), Back.KEY_BACK_GESTURE_INDICATOR_BLUR to (value == 2)))
            Back.KEY_BACK_GESTURE_HYPEROS_HAPTICS -> FunctionEdit(mapOf(
                key to if (value == 2) values[key] == true else value == 1,
                Back.KEY_BACK_GESTURE_HAPTICS_DISABLED to (value == 2)))
            Platform.KEY_LAUNCHER_RECENTS_HIDE_STATUS_BAR -> FunctionEdit(mapOf(
                key to (value == 2), Back.KEY_RECENTS_SHOW_STATUS_BAR to (value == 1)))
            in PowerSavePrefs.featureKeys -> {
                val master = Platform.KEY_POWER_SAVE_OVERRIDE_MASTER
                val selected = PowerSaveOverrideSelection.edit(values[master] == true,
                    PowerSavePrefs.featureKeys.associateWith { values[it] == true }, key, value as Boolean)
                FunctionEdit(selected + (master to true))
            }
            Platform.KEY_POWER_BUTTON_ACTION -> FunctionEdit(change, setOf(Platform.KEY_POWER_BUTTON_CTS))
            Camera.KEY_CAMERA_LEGENDARY_MOMENT_MODE -> FunctionEdit(change, setOf(Camera.KEY_CAMERA_LEGENDARY_MOMENT))
            Aod.KEY_AOD_PERCENT_POSITION -> {
                if (value == Aod.AOD_PERCENT_POSITION_DUO_CENTER &&
                    (values[Aod.KEY_AOD_DUO_ENABLED] != true ||
                        values[Aod.KEY_AOD_DUO_CENTER_CONTENT] == Aod.AOD_DUO_CENTER_SIGNAL)) null
                else FunctionEdit(change)
            }
            Aod.KEY_AOD_DUO_ENABLED, Aod.KEY_AOD_DUO_CENTER_CONTENT -> {
                if ((value == false || value == Aod.AOD_DUO_CENTER_SIGNAL) &&
                    values[Aod.KEY_AOD_PERCENT_POSITION] == Aod.AOD_PERCENT_POSITION_DUO_CENTER)
                    FunctionEdit(change + (Aod.KEY_AOD_PERCENT_POSITION to Aod.AOD_PERCENT_POSITION_RIGHT))
                else FunctionEdit(change)
            }
            else -> FunctionEdit(change)
        }
    }
}
