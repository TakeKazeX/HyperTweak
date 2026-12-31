package com.takekazex.hypertweak.settings.contract

import java.util.Collections

/** Copies a stored string set with every element type-checked, so a malformed value fails here. */
private fun checkedStringSet(value: Any): Set<String> =
    Collections.unmodifiableSet((value as Set<*>).mapTo(LinkedHashSet()) { it as String })

/** The selected replacement for the host signal icons. */
enum class SignalStyle { NORMAL, STACKED, DUO }

@ConsistentCopyVisibility
data class SlotsIconConfig internal constructor(val values: Map<String, Any>, val explicitSlotKeys: Set<String>) {
    fun value(key: String): Any? = values[key]
    fun boolean(key: String): Boolean = values[key] as Boolean
    fun int(key: String): Int = values[key] as Int
    fun float(key: String): Float = values[key] as Float
    fun string(key: String): String = values[key] as String
    val leftZen: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_ZEN) as Boolean
    val leftVolume: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_VOLUME) as Boolean
    val leftHotspot: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_HOTSPOT) as Boolean
    val leftAlarmClock: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_ALARM_CLOCK) as Boolean
    val leftLocation: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_LOCATION) as Boolean
    val leftBluetooth: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_BLUETOOTH) as Boolean
    val leftNfc: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_NFC) as Boolean
    val leftVpn: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_VPN) as Boolean
    val leftAirplane: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_AIRPLANE) as Boolean
    val leftHeadset: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_HEADSET) as Boolean
    val leftNetworkSpeed: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_NETWORK_SPEED) as Boolean
    val leftRotationLock: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_LEFT_ROTATION_LOCK) as Boolean
    val extBlocked: String get() = values.getValue(IconSettingsKeys.KEY_ICON_EXT_BLOCKED) as String
    val ignoreSysHide: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_IGNORE_SYS_HIDE) as Boolean
    val position: Int get() = values.getValue(IconTunerContract.KEY_POSITION) as Int
    val positionValues: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        checkedStringSet(values.getValue(IconTunerContract.KEY_POSITION_VALUES))
    }
    val positionReorder: Boolean get() = values.getValue(IconTunerContract.KEY_POSITION_REORDER) as Boolean

    /** Explicit per-slot modes with the extra-hidden list folded in; unset slots keep their default. */
    val slotModes: Map<String, Int> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        IconSettingsPreferencePolicy.slotModes(
            read = { slot ->
                IconSettingsPreferencePolicy.slotKey(slot).takeIf { it in explicitSlotKeys }?.let { values[it] as? Int }
            },
            extraHidden = IconSlotPolicy.parseSlotList(extBlocked)
        )
    }
    val leftMode: Int get() = values.getValue(IconTunerContract.KEY_LEFT_MODE) as Int
    val leftKeyguardCarrier: Int get() = values.getValue(IconTunerContract.KEY_LEFT_KEYGUARD_CARRIER) as Int
}

@ConsistentCopyVisibility
data class CellularIconConfig internal constructor(val values: Map<String, Any>) {
    fun value(key: String): Any? = values[key]
    fun boolean(key: String): Boolean = values[key] as Boolean
    fun int(key: String): Int = values[key] as Int
    fun float(key: String): Float = values[key] as Float
    fun string(key: String): String = values[key] as String
    val hideCellularActivity: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_ACTIVITY) as Boolean
    val hideCellularType: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_TYPE) as Boolean
    val cellularRoamMode: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_CELLULAR_ROAM_MODE) as Int
    val hideCellularVowifi: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_VOWIFI) as Boolean
    val hideCellularVolte: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_VOLTE) as Boolean
    val hideCellularVolteNoService: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_VOLTE_NO_SERVICE) as Boolean
    val hideCellularSpeechHd: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_SPEECH_HD) as Boolean
    val cellularTypeSingle: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_SINGLE) as Boolean
    val cellularTypeOrder: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_ORDER) as Int
    val cellularTypeCustom: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM) as Boolean
    val cellularTypeCustomVal: String get() = values.getValue(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM_VAL) as String
    val typeTypography: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_TYPE_TYPOGRAPHY) as Boolean
    val typeSizePercent: Float get() = values.getValue(IconSettingsKeys.KEY_ICON_TYPE_SIZE_PERCENT) as Float
    val typeWeight: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_TYPE_WEIGHT) as Int
    val cellularTypeSmall5ga: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_SMALL_5GA) as Boolean
    val stackedTypeHideDisconnect: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_STACKED_TYPE_HIDE_DISCONNECT) as Boolean
    val cellularTypeKeepOnWifi: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_KEEP_ON_WIFI) as Boolean
    val typeMarginStart: Float get() = values.getValue(IconSettingsKeys.KEY_ICON_TYPE_MARGIN_START) as Float
    val typeMarginEnd: Float get() = values.getValue(IconSettingsKeys.KEY_ICON_TYPE_MARGIN_END) as Float
}

@ConsistentCopyVisibility
data class WifiIconConfig internal constructor(val values: Map<String, Any>) {
    fun value(key: String): Any? = values[key]
    fun boolean(key: String): Boolean = values[key] as Boolean
    fun int(key: String): Int = values[key] as Int
    fun float(key: String): Float = values[key] as Float
    fun string(key: String): String = values[key] as String
    val hideWifiActivity: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_WIFI_ACTIVITY) as Boolean
    val hideWifiUnavailable: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_WIFI_UNAVAILABLE) as Boolean
    val wifiActivityRight: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_WIFI_ACTIVITY_RIGHT) as Boolean
    val wifiStandardMode: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_WIFI_STANDARD_MODE) as Int
    val wifiStandardMap: String get() = values.getValue(IconSettingsKeys.KEY_ICON_WIFI_STANDARD_MAP) as String
    val wifiPadding: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_WIFI_PADDING) as Boolean
    val wifiPaddingStartVal: Float get() = values.getValue(IconSettingsKeys.KEY_ICON_WIFI_PADDING_START_VAL) as Float
    val wifiPaddingEndVal: Float get() = values.getValue(IconSettingsKeys.KEY_ICON_WIFI_PADDING_END_VAL) as Float
}

@ConsistentCopyVisibility
data class NetworkIconConfig internal constructor(val values: Map<String, Any>) {
    fun value(key: String): Any? = values[key]
    fun boolean(key: String): Boolean = values[key] as Boolean
    fun int(key: String): Int = values[key] as Int
    fun float(key: String): Float = values[key] as Float
    fun string(key: String): String = values[key] as String
    val nonDefaultSimVisibility: Int get() = int(IconSettingsKeys.KEY_ICON_NON_DEFAULT_SIM_VISIBILITY)
    val hideNonDefaultSim: Boolean get() = nonDefaultSimVisibility != SimVisibilityPolicy.DEFAULT
    val simOneVisibility: Int get() = int(IconSettingsKeys.KEY_ICON_SIM_ONE_VISIBILITY)
    val hideSimOne: Boolean get() = simOneVisibility != SimVisibilityPolicy.DEFAULT
    val simTwoVisibility: Int get() = int(IconSettingsKeys.KEY_ICON_SIM_TWO_VISIBILITY)
    val hideSimTwo: Boolean get() = simTwoVisibility != SimVisibilityPolicy.DEFAULT
    val hideMobileOnWifi: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_MOBILE_ON_WIFI) as Boolean
}

@ConsistentCopyVisibility
data class StackedIconConfig internal constructor(val values: Map<String, Any>) {
    fun value(key: String): Any? = values[key]
    fun boolean(key: String): Boolean = values[key] as Boolean
    fun int(key: String): Int = values[key] as Int
    fun float(key: String): Float = values[key] as Float
    fun string(key: String): String = values[key] as String
    val mobileRowStyle: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_MOBILE_ROW_STYLE) as Int
    val stackedSignalStyle: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_STACKED_SIGNAL_STYLE) as Int
    val stackedWeight: Float get() = values.getValue(IconSettingsKeys.KEY_ICON_STACKED_WEIGHT) as Float
    val typeLabelStyle: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_STACKED_TYPE_LABEL_STYLE) as Int
    val barGap: Float get() = values.getValue(IconSettingsKeys.KEY_ICON_STACKED_BAR_GAP) as Float
    val typeGap: Float get() = values.getValue(IconSettingsKeys.KEY_ICON_STACKED_TYPE_GAP) as Float
    val sizePercent: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_STACKED_SIZE) as Int
    val marginStart: Float get() = values.getValue(IconSettingsKeys.KEY_ICON_STACKED_MARGIN_START) as Float
    val marginEnd: Float get() = values.getValue(IconSettingsKeys.KEY_ICON_STACKED_MARGIN_END) as Float
    val verticalOffset: Float get() = values.getValue(IconSettingsKeys.KEY_ICON_STACKED_VERTICAL_OFFSET) as Float
}

@ConsistentCopyVisibility
data class DuoIconConfig internal constructor(val values: Map<String, Any>) {
    fun value(key: String): Any? = values[key]
    fun boolean(key: String): Boolean = values[key] as Boolean
    fun int(key: String): Int = values[key] as Int
    fun float(key: String): Float = values[key] as Float
    fun string(key: String): String = values[key] as String
    val duoTopPercent: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_TOP_PERCENT) as Boolean
    val duoCellularDots: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_CELLULAR_DOTS) as Boolean
    val duoDualDots: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_DUAL_DOTS) as Boolean
    val duoClickExpand: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_CLICK_EXPAND) as Boolean
    val duoExpanded: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_EXPANDED) as Int
    val expandedSignalStyle: Int get() = int(IconSettingsKeys.KEY_ICON_DUO_EXPANDED_SIGNAL_STYLE)
    val duoSize: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_SIZE) as Int
    val duoMarginStart: Float get() = float(IconSettingsKeys.KEY_ICON_DUO_MARGIN_START)
    val duoRingScale: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_RING_SCALE) as Int
    val duoWifiScale: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_WIFI_SCALE) as Int
    val duoCellularScale: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_CELLULAR_SCALE) as Int
    val duoTypeScale: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_TYPE_SCALE) as Int
    val duoDotsScale: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_DOTS_SCALE) as Int
    val duoAirplaneScale: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_AIRPLANE_SCALE) as Int
    val duoBatteryScale: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_BATTERY_SCALE) as Int
    val duoPercentScale: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_DUO_PERCENT_SCALE) as Int
}

@ConsistentCopyVisibility
data class ControlCenterIconConfig internal constructor(val values: Map<String, Any>) {
    fun value(key: String): Any? = values[key]
    fun boolean(key: String): Boolean = values[key] as Boolean
    fun int(key: String): Int = values[key] as Int
    fun float(key: String): Float = values[key] as Float
    fun string(key: String): String = values[key] as String
    val hideCarrierOne: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_CARRIER_ONE) as Boolean
    val hideCarrierTwo: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_CARRIER_TWO) as Boolean
    val carrierHiding: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_CC_CARRIER_HIDING) as Int
    val nativeCarrierHiding: Int get() = if (CarrierRowVisibility.nativeControlsEnabled(hideDate, carrierTwoLine))
        carrierHiding else CarrierRowVisibility.NONE
    val hideCarrierHd: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_CARRIER_HD) as Boolean
    val hideLsCarrierOne: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_LS_CARRIER_ONE) as Boolean
    val hideLsCarrierTwo: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_HIDE_LS_CARRIER_TWO) as Boolean
    val carrierLeft: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_CARRIER_LEFT) as Boolean
    val hideDate: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_HIDE_DATE) as Boolean
    val networkFirstRow: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_NETWORK_FIRST_ROW) as Boolean
    val carrierTwoLine: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_CARRIER_TWO_LINE) as Boolean
    /** The stored per-slot choices; kept intact while a uniform row mode is selected. */
    val customIconRowOverrides: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        checkedStringSet(values.getValue(SystemUiSettingsKeys.KEY_CC_ICON_ROW_OVERRIDES))
    }
    val iconRowMode: Int get() = values.getValue(SystemUiSettingsKeys.KEY_CC_ICON_ROW_MODE) as Int
    /** The row table the runtime applies: the custom choices, or every offered slot in one row. */
    val iconRowOverrides: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        IconSlotPolicy.effectiveControlCenterRows(iconRowMode, customIconRowOverrides)
    }
    val carrierShowNonDataType: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_CARRIER_SHOW_NON_DATA_TYPE) as Boolean
    val carrierShowBadge: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_CARRIER_SHOW_BADGE) as Boolean
    val carrierBadgeOne: String get() = values.getValue(SystemUiSettingsKeys.KEY_CC_CARRIER_BADGE_ONE) as String
    val carrierBadgeTwo: String get() = values.getValue(SystemUiSettingsKeys.KEY_CC_CARRIER_BADGE_TWO) as String
    val privacyEnabled: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_PRIVACY_ENABLED) as Boolean
    val privacyCenter: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_PRIVACY_CENTER) as Boolean
    val privacyBackground: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_PRIVACY_BACKGROUND) as Boolean
    val privacyColored: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_PRIVACY_COLORED) as Boolean
    val privacyNames: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_PRIVACY_NAMES) as Boolean
    val privacyAllApps: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_PRIVACY_ALL_APPS) as Boolean
    val privacyArrow: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_PRIVACY_ARROW) as Boolean
    val privacyDot: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_PRIVACY_DOT) as Boolean
    val privacyIconSize: Int get() = values.getValue(SystemUiSettingsKeys.KEY_CC_PRIVACY_ICON_SIZE) as Int
    val privacyTextSize: Int get() = values.getValue(SystemUiSettingsKeys.KEY_CC_PRIVACY_TEXT_SIZE) as Int
    val privacyOffset: Int get() = values.getValue(SystemUiSettingsKeys.KEY_CC_PRIVACY_OFFSET) as Int
    val privacyIndicatorMode: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_PRIVACY_INDICATOR_MODE) as Int
    val privacyExcludedApps: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        checkedStringSet(values.getValue(IconSettingsKeys.KEY_ICON_PRIVACY_EXCLUDED_APPS))
    }
    val batteryPercentStyle: Int get() = values.getValue(SystemUiSettingsKeys.KEY_CC_BATTERY_PERCENT_STYLE) as Int
    val rotationLockIcon: Boolean get() = values.getValue(SystemUiSettingsKeys.KEY_CC_ROTATION_LOCK_ICON) as Boolean
}

@ConsistentCopyVisibility
data class MiscIconConfig internal constructor(val values: Map<String, Any>) {
    fun value(key: String): Any? = values[key]
    fun boolean(key: String): Boolean = values[key] as Boolean
    fun int(key: String): Int = values[key] as Int
    fun float(key: String): Float = values[key] as Float
    fun string(key: String): String = values[key] as String
    val mirrorAirplane: Boolean get() = values.getValue(IconSettingsKeys.KEY_ICON_MIRROR_AIRPLANE) as Boolean
    /** Read per panel gesture, so a change has no reload effect. */
    val panelTransition: Int get() = values.getValue(IconSettingsKeys.KEY_ICON_PANEL_TRANSITION) as Int
    val airplaneLabelModes: AirplaneLabelModes get() = AirplaneLabelModes(
        controlCenter = AirplaneLabelMode.fromStored(values.getValue(IconSettingsKeys.KEY_ICON_AIRPLANE_LABEL_CONTROL_CENTER) as Int),
        notification = AirplaneLabelMode.fromStored(values.getValue(IconSettingsKeys.KEY_ICON_AIRPLANE_LABEL_NOTIFICATION) as Int),
        keyguard = AirplaneLabelMode.fromStored(values.getValue(IconSettingsKeys.KEY_ICON_AIRPLANE_LABEL_KEYGUARD) as Int)
    )
    val networkSpeed: NetworkSpeedOptions get() = NetworkSpeedOptions(
        layout = NetworkSpeedLayout.entries[int(IconSettingsKeys.KEY_ICON_NET_SPEED_LAYOUT)],
        content = NetworkSpeedContent.entries[int(IconSettingsKeys.KEY_ICON_NET_SPEED_CONTENT)],
        textSizePercent = int(IconSettingsKeys.KEY_ICON_NET_SPEED_TEXT_SIZE),
        rowSpacingPercent = int(IconSettingsKeys.KEY_ICON_NET_SPEED_ROW_SPACING),
        weight = int(IconSettingsKeys.KEY_ICON_NET_SPEED_WEIGHT),
        arrow = NetworkSpeedArrow.entries[int(IconSettingsKeys.KEY_ICON_NET_SPEED_ARROW)],
        precision = NetworkSpeedPrecision.entries[int(IconSettingsKeys.KEY_ICON_NET_SPEED_PRECISION)],
        unit = NetworkSpeedUnit.entries[int(IconSettingsKeys.KEY_ICON_NET_SPEED_UNIT)],
        hideSlow = boolean(IconSettingsKeys.KEY_ICON_NET_SPEED_HIDE_SLOW),
        slowThresholdKb = int(IconSettingsKeys.KEY_ICON_NET_SPEED_SLOW_THRESHOLD),
        intervalSeconds = int(IconSettingsKeys.KEY_ICON_NET_SPEED_INTERVAL)
    )
    val regionSampling: Int get() = values.getValue(PlatformSettingsKeys.KEY_STATUSBAR_REGION_SAMPLING) as Int
    val notificationMax: Boolean get() = values.getValue(PlatformSettingsKeys.KEY_STATUSBAR_NOTIFICATION_MAX) as Boolean
    val notificationIconMax: Int get() = values.getValue(PlatformSettingsKeys.KEY_STATUSBAR_NOTIFICATION_ICON_MAX) as Int
}
@ConsistentCopyVisibility
data class IconConfig internal constructor(
    val signalStyle: SignalStyle,
    val slots: SlotsIconConfig,
    val cellular: CellularIconConfig,
    val wifi: WifiIconConfig,
    val network: NetworkIconConfig,
    val stacked: StackedIconConfig,
    val duo: DuoIconConfig,
    val controlCenter: ControlCenterIconConfig,
    val misc: MiscIconConfig,
) {
    val duoExpandedStacked: Boolean get() = signalStyle == SignalStyle.DUO && duo.expandedSignalStyle == 1
    val hasStackedSignal: Boolean get() = signalStyle == SignalStyle.STACKED || duoExpandedStacked
    /**
     * Home stacked Capsule only: the other families keep the standalone label, and Duo's expanded
     * stacked destination keeps its bars-only artwork.
     */
    val stackedRowTypeLabels: Boolean get() = signalStyle == SignalStyle.STACKED && stacked.typeLabelStyle == 1 &&
        SignalArtworkStyle.fromStored(stacked.stackedSignalStyle) == SignalArtworkStyle.CAPSULE
    val separateCellularType: Boolean get() =
        hasStackedSignal || cellular.boolean(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_SINGLE)
    val keepCellularTypeOnWifi: Boolean get() = cellular.boolean(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_KEEP_ON_WIFI)
    val typeHiddenWhenDisconnected: Boolean get() = cellular.boolean(IconSettingsKeys.KEY_ICON_STACKED_TYPE_HIDE_DISCONNECT)

    fun boolean(key: String): Boolean = value(key) as Boolean
    fun int(key: String): Int = value(key) as Int
    fun float(key: String): Float = value(key) as Float
    fun string(key: String): String = value(key) as String
    @Suppress("UNCHECKED_CAST")
    fun stringSet(key: String): Set<String> = value(key) as Set<String>

    fun value(key: String): Any? = when (key) {
        IconSettingsKeys.KEY_ICON_SIGNAL_STYLE -> signalStyle.ordinal
        IconSettingsKeys.KEY_ICON_STACKED_ENABLED -> signalStyle == SignalStyle.STACKED
        IconSettingsKeys.KEY_ICON_DUO_ENABLED -> signalStyle == SignalStyle.DUO
        else -> slots.value(key) ?: cellular.value(key) ?: wifi.value(key) ?: network.value(key) ?:
            stacked.value(key) ?: duo.value(key) ?: controlCenter.value(key) ?: misc.value(key)
    }
}

/** Reload effects are declared against decoded sections, so retired keys have no effect. */
internal object IconConfigReload {
    fun domains(before: IconConfig?, after: IconConfig?): Set<IndependentIconDomain>? {
        if (before == null || after == null) return null
        val effects = mutableSetOf<IndependentIconDomain>()
        if (before.signalStyle != after.signalStyle || before.duoExpandedStacked != after.duoExpandedStacked) {
            effects += setOf(IndependentIconDomain.POLICY, IndependentIconDomain.CELLULAR,
                IndependentIconDomain.CELLULAR_TYPE, IndependentIconDomain.MOBILE_SIGNAL)
            if (before.signalStyle == SignalStyle.DUO || after.signalStyle == SignalStyle.DUO)
                effects += IndependentIconDomain.DUO
        }
        if (before.slots != after.slots) {
            // Network slots and ordering affect installed pipelines and the native icon groups.
            val changed = (before.slots.values.keys + after.slots.values.keys).filter {
                before.slots.value(it) != after.slots.value(it) ||
                    (it in before.slots.explicitSlotKeys) != (it in after.slots.explicitSlotKeys)
            }
            val networkSlots = IconSlotPolicy.SIGNAL_SLOTS + listOf(
                IconSlotPolicy.SLOT_MOBILE, "demo_mobile", "stacked_mobile", "no_sim",
                IconSlotPolicy.SLOT_WIFI, IconSlotPolicy.SLOT_DEMO_WIFI, "network_speed", "net_speed"
            )
            if (changed.any { it == IconSettingsKeys.KEY_ICON_EXT_BLOCKED ||
                it == IconSettingsKeys.KEY_ICON_IGNORE_SYS_HIDE ||
                it == IconTunerContract.KEY_POSITION || it == IconTunerContract.KEY_POSITION_VALUES ||
                it == IconTunerContract.KEY_POSITION_REORDER ||
                it.startsWith(IconSettingsPreferencePolicy.SLOT_KEY_PREFIX) &&
                it.removePrefix(IconSettingsPreferencePolicy.SLOT_KEY_PREFIX) in networkSlots } ||
                after.slots.boolean(IconTunerContract.KEY_POSITION_REORDER)) return null
            effects += IndependentIconDomain.POLICY
        }
        val oldCell = before.cellular
        val newCell = after.cellular
        if (oldCell.cellularTypeSingle != newCell.cellularTypeSingle) return null
        if (oldCell.hideCellularActivity != newCell.hideCellularActivity || oldCell.hideCellularType != newCell.hideCellularType ||
            oldCell.cellularRoamMode != newCell.cellularRoamMode || oldCell.hideCellularVowifi != newCell.hideCellularVowifi ||
            oldCell.hideCellularVolte != newCell.hideCellularVolte || oldCell.hideCellularVolteNoService != newCell.hideCellularVolteNoService ||
            oldCell.hideCellularSpeechHd != newCell.hideCellularSpeechHd) effects += IndependentIconDomain.CELLULAR
        val typeVisibilityChanged = oldCell.cellularTypeKeepOnWifi != newCell.cellularTypeKeepOnWifi ||
            oldCell.stackedTypeHideDisconnect != newCell.stackedTypeHideDisconnect
        if (typeVisibilityChanged) {
            if (after.separateCellularType) return null
            effects += setOf(IndependentIconDomain.DUO, IndependentIconDomain.CONTROL_CENTER_HEADER)
        }
        // Under stacked signal the label side is the slot order of the bars and `mobile`.
        if (after.hasStackedSignal &&
            IconSettingsPreferencePolicy.stackedTypeLeading(oldCell.cellularTypeOrder) !=
            IconSettingsPreferencePolicy.stackedTypeLeading(newCell.cellularTypeOrder)) return null
        if (oldCell.cellularTypeOrder != newCell.cellularTypeOrder || oldCell.cellularTypeCustom != newCell.cellularTypeCustom ||
            oldCell.cellularTypeCustomVal != newCell.cellularTypeCustomVal ||
            oldCell.typeMarginStart != newCell.typeMarginStart || oldCell.typeMarginEnd != newCell.typeMarginEnd)
            effects += IndependentIconDomain.CELLULAR_TYPE
        if (oldCell.cellularTypeSmall5ga != newCell.cellularTypeSmall5ga || oldCell.typeTypography != newCell.typeTypography ||
            oldCell.typeSizePercent != newCell.typeSizePercent || oldCell.typeWeight != newCell.typeWeight)
            effects += setOf(IndependentIconDomain.CELLULAR_TYPE, IndependentIconDomain.DUO, IndependentIconDomain.CONTROL_CENTER_HEADER)
        if (before.wifi != after.wifi) {
            effects += IndependentIconDomain.WIFI
            if (before.wifi.hideWifiUnavailable != after.wifi.hideWifiUnavailable)
                effects += setOf(IndependentIconDomain.DUO, IndependentIconDomain.CONTROL_CENTER_HEADER)
        }
        if (before.network != after.network) effects += setOf(IndependentIconDomain.POLICY, IndependentIconDomain.MOBILE_SIGNAL,
            IndependentIconDomain.DUO, IndependentIconDomain.CONTROL_CENTER_HEADER)
        if (before.stacked != after.stacked) {
            effects += setOf(IndependentIconDomain.MOBILE_SIGNAL, IndependentIconDomain.DUO,
                IndependentIconDomain.CONTROL_CENTER_HEADER)
        }
        // Per-row labels claim the whole native row instead of leaving its standalone label.
        if (before.stackedRowTypeLabels != after.stackedRowTypeLabels) effects += IndependentIconDomain.POLICY
        // Per-row labels are drawn by the stacked renderer from the cellular type settings.
        if (after.stackedRowTypeLabels && (oldCell.hideCellularType != newCell.hideCellularType ||
                oldCell.cellularTypeCustom != newCell.cellularTypeCustom ||
                oldCell.cellularTypeCustomVal != newCell.cellularTypeCustomVal ||
                oldCell.cellularTypeSmall5ga != newCell.cellularTypeSmall5ga || oldCell.typeTypography != newCell.typeTypography ||
                oldCell.typeSizePercent != newCell.typeSizePercent || oldCell.typeWeight != newCell.typeWeight))
            effects += IndependentIconDomain.MOBILE_SIGNAL
        if (before.duo != after.duo) effects += IndependentIconDomain.DUO
        val oldCc = before.controlCenter
        val newCc = after.controlCenter
        if (oldCc.carrierHiding != newCc.carrierHiding)
            effects += IndependentIconDomain.CONTROL_CENTER_HEADER
        if (oldCc.carrierLeft != newCc.carrierLeft || oldCc.networkFirstRow != newCc.networkFirstRow ||
            oldCc.carrierShowNonDataType != newCc.carrierShowNonDataType ||
            oldCc.carrierShowBadge != newCc.carrierShowBadge || oldCc.carrierBadgeOne != newCc.carrierBadgeOne ||
            oldCc.carrierBadgeTwo != newCc.carrierBadgeTwo || oldCc.hideCarrierOne != newCc.hideCarrierOne ||
            oldCc.hideCarrierTwo != newCc.hideCarrierTwo || oldCc.hideCarrierHd != newCc.hideCarrierHd ||
            oldCc.hideLsCarrierOne != newCc.hideLsCarrierOne || oldCc.hideLsCarrierTwo != newCc.hideLsCarrierTwo)
            effects += setOf(IndependentIconDomain.CONTROL_CENTER_HEADER, IndependentIconDomain.DUO)
        if (oldCc.hideDate != newCc.hideDate || oldCc.carrierTwoLine != newCc.carrierTwoLine)
            effects += setOf(IndependentIconDomain.CONTROL_CENTER_HEADER, IndependentIconDomain.DUO, IndependentIconDomain.POLICY)
        if (oldCc.iconRowOverrides != newCc.iconRowOverrides) effects += IndependentIconDomain.POLICY
        if (oldCc.privacyEnabled != newCc.privacyEnabled || oldCc.privacyCenter != newCc.privacyCenter ||
            oldCc.privacyOffset != newCc.privacyOffset) effects += IndependentIconDomain.CONTROL_CENTER_HEADER
        if (oldCc.batteryPercentStyle != newCc.batteryPercentStyle)
            effects += setOf(IndependentIconDomain.CC_BATTERY, IndependentIconDomain.DUO)
        if (oldCc.rotationLockIcon != newCc.rotationLockIcon)
            effects += setOf(IndependentIconDomain.ROTATION_LOCK, IndependentIconDomain.POLICY)
        if (after.slots.positionReorder && (oldCc.hideDate != newCc.hideDate ||
                oldCc.carrierTwoLine != newCc.carrierTwoLine || oldCc.rotationLockIcon != newCc.rotationLockIcon)) return null
        fun miscChanged(key: String) = before.misc.value(key) != after.misc.value(key)
        if (miscChanged(PlatformSettingsKeys.KEY_STATUSBAR_REGION_SAMPLING)) effects += IndependentIconDomain.SAMPLING
        if (miscChanged(PlatformSettingsKeys.KEY_STATUSBAR_NOTIFICATION_MAX) ||
            miscChanged(PlatformSettingsKeys.KEY_STATUSBAR_NOTIFICATION_ICON_MAX)) effects += IndependentIconDomain.NOTIFICATIONS
        if (before.misc.networkSpeed != after.misc.networkSpeed) effects += IndependentIconDomain.NETWORK_SPEED
        // Compact control-center rows draw their own label, so label options also reach the header owners.
        if (miscChanged(IconSettingsKeys.KEY_ICON_MIRROR_AIRPLANE)) effects += setOf(
            IndependentIconDomain.AIRPLANE, IndependentIconDomain.DUO, IndependentIconDomain.CONTROL_CENTER_HEADER)
        if (before.misc.airplaneLabelModes != after.misc.airplaneLabelModes) effects += setOf(
            IndependentIconDomain.AIRPLANE, IndependentIconDomain.CONTROL_CENTER_HEADER)
        return effects
    }
}

object IconConfigDecoder {
    private val defaults: Map<String, Any> = buildMap {
        put(IconSettingsKeys.KEY_ICON_LEFT_ZEN, false)
        put(IconSettingsKeys.KEY_ICON_LEFT_VOLUME, false)
        put(IconSettingsKeys.KEY_ICON_LEFT_HOTSPOT, false)
        put(IconSettingsKeys.KEY_ICON_LEFT_ALARM_CLOCK, false)
        put(IconSettingsKeys.KEY_ICON_LEFT_LOCATION, false)
        put(IconSettingsKeys.KEY_ICON_LEFT_BLUETOOTH, false)
        put(IconSettingsKeys.KEY_ICON_LEFT_NFC, false)
        put(IconSettingsKeys.KEY_ICON_LEFT_VPN, false)
        put(IconSettingsKeys.KEY_ICON_LEFT_AIRPLANE, false)
        put(IconSettingsKeys.KEY_ICON_LEFT_HEADSET, false)
        put(IconSettingsKeys.KEY_ICON_LEFT_NETWORK_SPEED, false)
        put(IconSettingsKeys.KEY_ICON_LEFT_ROTATION_LOCK, false)
        put(IconSettingsKeys.KEY_ICON_EXT_BLOCKED, "")
        put(IconSettingsKeys.KEY_ICON_IGNORE_SYS_HIDE, false)
        put(IconSettingsKeys.KEY_ICON_PRIVACY_INDICATOR_MODE, PrivacyIndicatorPolicy.MODE_DEFAULT)
        put(IconSettingsKeys.KEY_ICON_PRIVACY_EXCLUDED_APPS, emptySet<String>())
        put(IconTunerContract.KEY_POSITION, 0)
        put(IconTunerContract.KEY_POSITION_VALUES, emptySet<String>())
        put(IconTunerContract.KEY_POSITION_REORDER, false)
        put(IconTunerContract.KEY_LEFT_MODE, 0)
        put(IconTunerContract.KEY_LEFT_KEYGUARD_CARRIER, IconTunerContract.LEFT_KEYGUARD_CARRIER_REPLACE)
        put(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_ACTIVITY, false)
        put(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_TYPE, false)
        put(IconSettingsKeys.KEY_ICON_CELLULAR_ROAM_MODE, 0)
        put(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_VOWIFI, false)
        put(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_VOLTE, false)
        put(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_VOLTE_NO_SERVICE, false)
        put(IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_SPEECH_HD, false)
        put(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_SINGLE, false)
        put(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_ORDER, 0)
        put(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM, false)
        put(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM_VAL, "")
        put(IconSettingsKeys.KEY_ICON_TYPE_TYPOGRAPHY, false)
        put(IconSettingsKeys.KEY_ICON_TYPE_SIZE_PERCENT, 100f)
        put(IconSettingsKeys.KEY_ICON_TYPE_WEIGHT, 400)
        put(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_SMALL_5GA, false)
        put(IconSettingsKeys.KEY_ICON_STACKED_TYPE_HIDE_DISCONNECT, false)
        put(IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_KEEP_ON_WIFI, false)
        put(IconSettingsKeys.KEY_ICON_TYPE_MARGIN_START, 0f) // StackedSpacing.DEFAULT_TYPE_MARGIN_DP
        put(IconSettingsKeys.KEY_ICON_TYPE_MARGIN_END, 0f)
        put(IconSettingsKeys.KEY_ICON_HIDE_WIFI_ACTIVITY, false)
        put(IconSettingsKeys.KEY_ICON_HIDE_WIFI_UNAVAILABLE, false)
        put(IconSettingsKeys.KEY_ICON_WIFI_ACTIVITY_RIGHT, false)
        put(IconSettingsKeys.KEY_ICON_WIFI_STANDARD_MODE, 0)
        put(IconSettingsKeys.KEY_ICON_WIFI_STANDARD_MAP, "4,5,6,7,8")
        put(IconSettingsKeys.KEY_ICON_WIFI_PADDING, false)
        put(IconSettingsKeys.KEY_ICON_WIFI_PADDING_START_VAL, 0f)
        put(IconSettingsKeys.KEY_ICON_WIFI_PADDING_END_VAL, 0f)
        put(IconSettingsKeys.KEY_ICON_SIM_ONE_VISIBILITY, 0)
        put(IconSettingsKeys.KEY_ICON_SIM_TWO_VISIBILITY, 0)
        put(IconSettingsKeys.KEY_ICON_NON_DEFAULT_SIM_VISIBILITY, 0)
        put(IconSettingsKeys.KEY_ICON_HIDE_SIM_ONE, false)
        put(IconSettingsKeys.KEY_ICON_HIDE_SIM_TWO, false)
        put(IconSettingsKeys.KEY_ICON_HIDE_MOBILE_ON_WIFI, false)
        put(IconSettingsKeys.KEY_ICON_STACKED_SIGNAL_STYLE, 0)
        put(IconSettingsKeys.KEY_ICON_STACKED_TYPE_LABEL_STYLE, 0)
        put(IconSettingsKeys.KEY_ICON_STACKED_BAR_GAP, 0f) // StackedSpacing.DEFAULT_BAR_GAP_DP
        put(IconSettingsKeys.KEY_ICON_STACKED_TYPE_GAP, 2f) // StackedSpacing.DEFAULT_TYPE_GAP_DP
        put(IconSettingsKeys.KEY_ICON_STACKED_SIZE, 100) // StackedSpacing.DEFAULT_SIZE_PERCENT
        put(IconSettingsKeys.KEY_ICON_STACKED_MARGIN_START, 0f) // StackedSpacing.DEFAULT_MARGIN_DP
        put(IconSettingsKeys.KEY_ICON_STACKED_MARGIN_END, 0f)
        put(IconSettingsKeys.KEY_ICON_STACKED_VERTICAL_OFFSET, 0f) // StackedSpacing.DEFAULT_VERTICAL_OFFSET_DP
        put(IconSettingsKeys.KEY_ICON_STACKED_WEIGHT, 0f)
        put(IconSettingsKeys.KEY_ICON_DUO_TOP_PERCENT, false)
        put(IconSettingsKeys.KEY_ICON_DUO_CELLULAR_DOTS, false)
        put(IconSettingsKeys.KEY_ICON_DUO_DUAL_DOTS, false)
        put(IconSettingsKeys.KEY_ICON_DUO_CLICK_EXPAND, true)
        put(IconSettingsKeys.KEY_ICON_DUO_EXPANDED, 1)
        put(IconSettingsKeys.KEY_ICON_DUO_EXPANDED_SIGNAL_STYLE, 0)
        put(IconSettingsKeys.KEY_ICON_DUO_SIZE, 26)
        put(IconSettingsKeys.KEY_ICON_DUO_MARGIN_START, DuoSpacing.DEFAULT_MARGIN_START_DP)
        put(IconSettingsKeys.KEY_ICON_DUO_RING_SCALE, 100)
        put(IconSettingsKeys.KEY_ICON_DUO_WIFI_SCALE, 100)
        put(IconSettingsKeys.KEY_ICON_DUO_CELLULAR_SCALE, 100)
        put(IconSettingsKeys.KEY_ICON_DUO_TYPE_SCALE, 100)
        put(IconSettingsKeys.KEY_ICON_DUO_DOTS_SCALE, 100)
        put(IconSettingsKeys.KEY_ICON_DUO_AIRPLANE_SCALE, 100)
        put(IconSettingsKeys.KEY_ICON_DUO_BATTERY_SCALE, 100)
        put(IconSettingsKeys.KEY_ICON_DUO_PERCENT_SCALE, 100)
        put(IconSettingsKeys.KEY_ICON_HIDE_CARRIER_ONE, false)
        put(IconSettingsKeys.KEY_ICON_HIDE_CARRIER_TWO, false)
        put(IconSettingsKeys.KEY_ICON_CC_CARRIER_HIDING, 0)
        put(IconSettingsKeys.KEY_ICON_HIDE_CARRIER_HD, false)
        put(IconSettingsKeys.KEY_ICON_HIDE_LS_CARRIER_ONE, false)
        put(IconSettingsKeys.KEY_ICON_HIDE_LS_CARRIER_TWO, false)
        put(SystemUiSettingsKeys.KEY_CC_CARRIER_LEFT, false)
        put(SystemUiSettingsKeys.KEY_CC_HIDE_DATE, false)
        put(SystemUiSettingsKeys.KEY_CC_NETWORK_FIRST_ROW, false)
        put(SystemUiSettingsKeys.KEY_CC_CARRIER_TWO_LINE, false)
        put(SystemUiSettingsKeys.KEY_CC_ICON_ROW_OVERRIDES, emptySet<String>())
        put(SystemUiSettingsKeys.KEY_CC_ICON_ROW_MODE, 0)
        put(SystemUiSettingsKeys.KEY_CC_CARRIER_SHOW_NON_DATA_TYPE, false)
        put(SystemUiSettingsKeys.KEY_CC_CARRIER_SHOW_BADGE, true)
        put(SystemUiSettingsKeys.KEY_CC_CARRIER_BADGE_ONE, "1")
        put(SystemUiSettingsKeys.KEY_CC_CARRIER_BADGE_TWO, "2")
        put(SystemUiSettingsKeys.KEY_CC_PRIVACY_ENABLED, false)
        put(SystemUiSettingsKeys.KEY_CC_PRIVACY_CENTER, true)
        put(SystemUiSettingsKeys.KEY_CC_PRIVACY_BACKGROUND, false)
        put(SystemUiSettingsKeys.KEY_CC_PRIVACY_COLORED, true)
        put(SystemUiSettingsKeys.KEY_CC_PRIVACY_NAMES, true)
        put(SystemUiSettingsKeys.KEY_CC_PRIVACY_ALL_APPS, true)
        put(SystemUiSettingsKeys.KEY_CC_PRIVACY_ARROW, true)
        put(SystemUiSettingsKeys.KEY_CC_PRIVACY_DOT, false)
        put(SystemUiSettingsKeys.KEY_CC_PRIVACY_ICON_SIZE, ControlCenterPrivacyPolicy.DEFAULT_ICON_SIZE)
        put(SystemUiSettingsKeys.KEY_CC_PRIVACY_TEXT_SIZE, ControlCenterPrivacyPolicy.DEFAULT_TEXT_SIZE)
        put(SystemUiSettingsKeys.KEY_CC_PRIVACY_OFFSET, ControlCenterPrivacyPolicy.DEFAULT_OFFSET)
        put(SystemUiSettingsKeys.KEY_CC_BATTERY_PERCENT_STYLE, 0)
        put(SystemUiSettingsKeys.KEY_CC_ROTATION_LOCK_ICON, false)
        put(IconSettingsKeys.KEY_ICON_HIDE_NON_DEFAULT_SIM, false)
        put(IconSettingsKeys.KEY_ICON_MIRROR_AIRPLANE, false)
        put(IconSettingsKeys.KEY_ICON_PANEL_TRANSITION, 0)
        put(IconSettingsKeys.KEY_ICON_AIRPLANE_LABEL_CONTROL_CENTER, 0)
        put(IconSettingsKeys.KEY_ICON_AIRPLANE_LABEL_NOTIFICATION, 0)
        put(IconSettingsKeys.KEY_ICON_AIRPLANE_LABEL_KEYGUARD, 0)
        put(IconSettingsKeys.KEY_ICON_MOBILE_ROW_STYLE, 0)
        put(PlatformSettingsKeys.KEY_STATUSBAR_REGION_SAMPLING, 0)
        put(PlatformSettingsKeys.KEY_STATUSBAR_NOTIFICATION_MAX, false)
        put(PlatformSettingsKeys.KEY_STATUSBAR_NOTIFICATION_ICON_MAX, 3)
        put(IconSettingsKeys.KEY_ICON_NET_SPEED_LAYOUT, 0)
        put(IconSettingsKeys.KEY_ICON_NET_SPEED_CONTENT, 0)
        put(IconSettingsKeys.KEY_ICON_NET_SPEED_TEXT_SIZE, 100) // NetworkSpeedOptions.DEFAULT_TEXT_SIZE_PERCENT
        put(IconSettingsKeys.KEY_ICON_NET_SPEED_ROW_SPACING, 100) // NetworkSpeedOptions.DEFAULT_ROW_SPACING_PERCENT
        put(IconSettingsKeys.KEY_ICON_NET_SPEED_WEIGHT, 630) // NetworkSpeedOptions.DEFAULT_WEIGHT
        put(IconSettingsKeys.KEY_ICON_NET_SPEED_ARROW, 0)
        put(IconSettingsKeys.KEY_ICON_NET_SPEED_PRECISION, 0)
        put(IconSettingsKeys.KEY_ICON_NET_SPEED_UNIT, 0)
        put(IconSettingsKeys.KEY_ICON_NET_SPEED_HIDE_SLOW, false)
        put(IconSettingsKeys.KEY_ICON_NET_SPEED_SLOW_THRESHOLD, 10) // NetworkSpeedOptions.DEFAULT_THRESHOLD_KB
        put(IconSettingsKeys.KEY_ICON_NET_SPEED_INTERVAL, 0)
        put(IconSettingsKeys.KEY_ICON_SIGNAL_STYLE, 0)
        IconSlotPolicy.configurableSlots.forEach { put(IconSettingsPreferencePolicy.slotKey(it), 0) }
    }
    fun defaultValue(key: String): Any? = defaults[key]
    fun decode(raw: (String) -> Any?): IconConfig {
        val read = IconConfigMigration.reader(raw)
        val explicitSlotKeys = mutableSetOf<String>()
        fun section(keys: Set<String>): Map<String, Any> = Collections.unmodifiableMap(keys.associateWith { key ->
            val fallback = defaults.getValue(key)
            val value = read(key)
            if (key.startsWith(IconSettingsPreferencePolicy.SLOT_KEY_PREFIX) && value is Int) explicitSlotKeys += key
            if (value != null && (fallback is Set<*> && value is Set<*> || fallback !is Set<*> && fallback::class == value::class)) {
                when {
                    key == IconSettingsKeys.KEY_ICON_PRIVACY_EXCLUDED_APPS && value is Set<*> ->
                        Collections.unmodifiableSet(PrivacyIndicatorPolicy.normalizeExcludedApps(value.filterIsInstance<String>()))
                    value is Set<*> -> Collections.unmodifiableSet(value.filterIsInstance<String>().toSet())
                    key == IconSettingsKeys.KEY_ICON_PRIVACY_INDICATOR_MODE ->
                        PrivacyIndicatorPolicy.normalizeMode(value as Int)
                    key == IconTunerContract.KEY_LEFT_MODE -> (value as Int).coerceIn(0, 2)
                    key == SystemUiSettingsKeys.KEY_CC_ICON_ROW_MODE -> (value as Int).takeIf { it in 0..2 }
                        ?: IconSlotPolicy.CC_ROW_MODE_CUSTOM
                    key == IconTunerContract.KEY_LEFT_KEYGUARD_CARRIER -> (value as Int).takeIf { it in 0..1 }
                        ?: IconTunerContract.LEFT_KEYGUARD_CARRIER_REPLACE
                    key == IconSettingsKeys.KEY_ICON_CELLULAR_ROAM_MODE ||
                        key == IconSettingsKeys.KEY_ICON_WIFI_STANDARD_MODE -> (value as Int).coerceIn(0, 3)
                    key == IconSettingsKeys.KEY_ICON_STACKED_SIGNAL_STYLE -> SignalArtworkStyle.fromStored(value as Int).storedValue
                    key == IconSettingsKeys.KEY_ICON_STACKED_BAR_GAP -> StackedSpacing.barGap(value as Float)
                    key == IconSettingsKeys.KEY_ICON_STACKED_TYPE_GAP -> StackedSpacing.typeGap(value as Float)
                    key == IconSettingsKeys.KEY_ICON_STACKED_SIZE -> StackedSpacing.size(value as Int)
                    key == IconSettingsKeys.KEY_ICON_STACKED_MARGIN_START ||
                        key == IconSettingsKeys.KEY_ICON_STACKED_MARGIN_END -> StackedSpacing.margin(value as Float)
                    key == IconSettingsKeys.KEY_ICON_STACKED_VERTICAL_OFFSET -> StackedSpacing.verticalOffset(value as Float)
                    key == IconSettingsKeys.KEY_ICON_TYPE_MARGIN_START ||
                        key == IconSettingsKeys.KEY_ICON_TYPE_MARGIN_END -> StackedSpacing.typeMargin(value as Float)
                    key == IconSettingsKeys.KEY_ICON_DUO_MARGIN_START -> DuoSpacing.marginStart(value as Float)
                    key == IconSettingsKeys.KEY_ICON_CC_CARRIER_HIDING -> CarrierRowVisibility.normalize(value as Int)
                    key == IconSettingsKeys.KEY_ICON_DUO_EXPANDED_SIGNAL_STYLE ||
                        key == IconSettingsKeys.KEY_ICON_PANEL_TRANSITION ||
                        key == IconSettingsKeys.KEY_ICON_STACKED_TYPE_LABEL_STYLE -> (value as Int).takeIf { it in 0..1 } ?: 0
                    key == IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_ORDER -> (value as Int).takeIf { it in 0..3 } ?: 0
                    key == IconSettingsKeys.KEY_ICON_SIM_ONE_VISIBILITY ||
                        key == IconSettingsKeys.KEY_ICON_SIM_TWO_VISIBILITY ||
                        key == IconSettingsKeys.KEY_ICON_NON_DEFAULT_SIM_VISIBILITY ||
                        key == SystemUiSettingsKeys.KEY_CC_BATTERY_PERCENT_STYLE -> (value as Int).takeIf { it in 0..2 } ?: 0
                    key == IconSettingsKeys.KEY_ICON_NET_SPEED_LAYOUT -> (value as Int).takeIf { it in NetworkSpeedLayout.entries.indices } ?: 0
                    key == IconSettingsKeys.KEY_ICON_NET_SPEED_CONTENT -> (value as Int).takeIf { it in NetworkSpeedContent.entries.indices } ?: 0
                    key == IconSettingsKeys.KEY_ICON_NET_SPEED_TEXT_SIZE -> (value as Int).coerceIn(NetworkSpeedOptions.TEXT_SIZE_RANGE_PERCENT)
                    key == IconSettingsKeys.KEY_ICON_NET_SPEED_ROW_SPACING -> (value as Int).coerceIn(NetworkSpeedOptions.ROW_SPACING_RANGE_PERCENT)
                    key == IconSettingsKeys.KEY_ICON_NET_SPEED_WEIGHT -> (value as Int).coerceIn(NetworkSpeedOptions.WEIGHT_RANGE)
                    key == IconSettingsKeys.KEY_ICON_NET_SPEED_ARROW -> (value as Int).takeIf { it in NetworkSpeedArrow.entries.indices } ?: 0
                    key == IconSettingsKeys.KEY_ICON_NET_SPEED_PRECISION -> (value as Int).takeIf { it in NetworkSpeedPrecision.entries.indices } ?: 0
                    key == IconSettingsKeys.KEY_ICON_NET_SPEED_UNIT -> (value as Int).takeIf { it in NetworkSpeedUnit.entries.indices } ?: 0
                    key == IconSettingsKeys.KEY_ICON_NET_SPEED_SLOW_THRESHOLD -> (value as Int).coerceIn(NetworkSpeedOptions.THRESHOLD_RANGE_KB)
                    key == IconSettingsKeys.KEY_ICON_NET_SPEED_INTERVAL -> (value as Int).takeIf { it in NetworkSpeedOptions.INTERVAL_RANGE } ?: 0
                    key in airplaneLabelKeys -> AirplaneLabelMode.fromStored(value as Int).storedValue
                    else -> value
                }
            } else if (fallback is Set<*>) Collections.unmodifiableSet(fallback.filterIsInstance<String>().toSet()) else fallback
        })
        val style = SignalStyle.entries.getOrNull(read(IconSettingsKeys.KEY_ICON_SIGNAL_STYLE) as? Int ?: 0) ?: SignalStyle.NORMAL
        return IconConfig(style,
            SlotsIconConfig(section(slotsKeys), Collections.unmodifiableSet(explicitSlotKeys.toSet())),
            CellularIconConfig(section(cellularKeys)),
            WifiIconConfig(section(wifiKeys)),
            NetworkIconConfig(section(networkKeys)),
            StackedIconConfig(section(stackedKeys)),
            DuoIconConfig(section(duoKeys)),
            ControlCenterIconConfig(section(controlCenterKeys)),
            MiscIconConfig(section(miscKeys)),
        )
    }
    private val slotsKeys: Set<String> = setOf(
        IconSettingsKeys.KEY_ICON_LEFT_ZEN,
        IconSettingsKeys.KEY_ICON_LEFT_VOLUME,
        IconSettingsKeys.KEY_ICON_LEFT_HOTSPOT,
        IconSettingsKeys.KEY_ICON_LEFT_ALARM_CLOCK,
        IconSettingsKeys.KEY_ICON_LEFT_LOCATION,
        IconSettingsKeys.KEY_ICON_LEFT_BLUETOOTH,
        IconSettingsKeys.KEY_ICON_LEFT_NFC,
        IconSettingsKeys.KEY_ICON_LEFT_VPN,
        IconSettingsKeys.KEY_ICON_LEFT_AIRPLANE,
        IconSettingsKeys.KEY_ICON_LEFT_HEADSET,
        IconSettingsKeys.KEY_ICON_LEFT_NETWORK_SPEED,
        IconSettingsKeys.KEY_ICON_LEFT_ROTATION_LOCK,
        IconSettingsKeys.KEY_ICON_EXT_BLOCKED,
        IconSettingsKeys.KEY_ICON_IGNORE_SYS_HIDE,
        IconTunerContract.KEY_POSITION,
        IconTunerContract.KEY_POSITION_VALUES,
        IconTunerContract.KEY_POSITION_REORDER,
        IconTunerContract.KEY_LEFT_MODE,
        IconTunerContract.KEY_LEFT_KEYGUARD_CARRIER,
    ) + IconSlotPolicy.configurableSlots.map(IconSettingsPreferencePolicy::slotKey)
    private val cellularKeys: Set<String> = setOf(
        IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_ACTIVITY,
        IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_TYPE,
        IconSettingsKeys.KEY_ICON_CELLULAR_ROAM_MODE,
        IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_VOWIFI,
        IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_VOLTE,
        IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_VOLTE_NO_SERVICE,
        IconSettingsKeys.KEY_ICON_HIDE_CELLULAR_SPEECH_HD,
        IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_SINGLE,
        IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_ORDER,
        IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM,
        IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM_VAL,
        IconSettingsKeys.KEY_ICON_TYPE_TYPOGRAPHY,
        IconSettingsKeys.KEY_ICON_TYPE_SIZE_PERCENT,
        IconSettingsKeys.KEY_ICON_TYPE_WEIGHT,
        IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_SMALL_5GA,
        IconSettingsKeys.KEY_ICON_STACKED_TYPE_HIDE_DISCONNECT,
        IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_KEEP_ON_WIFI,
        IconSettingsKeys.KEY_ICON_TYPE_MARGIN_START,
        IconSettingsKeys.KEY_ICON_TYPE_MARGIN_END,
    )
    private val wifiKeys: Set<String> = setOf(
        IconSettingsKeys.KEY_ICON_HIDE_WIFI_ACTIVITY,
        IconSettingsKeys.KEY_ICON_HIDE_WIFI_UNAVAILABLE,
        IconSettingsKeys.KEY_ICON_WIFI_ACTIVITY_RIGHT,
        IconSettingsKeys.KEY_ICON_WIFI_STANDARD_MODE,
        IconSettingsKeys.KEY_ICON_WIFI_STANDARD_MAP,
        IconSettingsKeys.KEY_ICON_WIFI_PADDING,
        IconSettingsKeys.KEY_ICON_WIFI_PADDING_START_VAL,
        IconSettingsKeys.KEY_ICON_WIFI_PADDING_END_VAL,
    )
    private val networkKeys: Set<String> = setOf(
        IconSettingsKeys.KEY_ICON_SIM_ONE_VISIBILITY,
        IconSettingsKeys.KEY_ICON_SIM_TWO_VISIBILITY,
        IconSettingsKeys.KEY_ICON_NON_DEFAULT_SIM_VISIBILITY,
        IconSettingsKeys.KEY_ICON_HIDE_NON_DEFAULT_SIM,
        IconSettingsKeys.KEY_ICON_HIDE_SIM_ONE,
        IconSettingsKeys.KEY_ICON_HIDE_SIM_TWO,
        IconSettingsKeys.KEY_ICON_HIDE_MOBILE_ON_WIFI,
    )
    private val stackedKeys: Set<String> = setOf(
        IconSettingsKeys.KEY_ICON_MOBILE_ROW_STYLE,
        IconSettingsKeys.KEY_ICON_STACKED_SIGNAL_STYLE,
        IconSettingsKeys.KEY_ICON_STACKED_TYPE_LABEL_STYLE,
        IconSettingsKeys.KEY_ICON_STACKED_BAR_GAP,
        IconSettingsKeys.KEY_ICON_STACKED_TYPE_GAP,
        IconSettingsKeys.KEY_ICON_STACKED_SIZE,
        IconSettingsKeys.KEY_ICON_STACKED_MARGIN_START,
        IconSettingsKeys.KEY_ICON_STACKED_MARGIN_END,
        IconSettingsKeys.KEY_ICON_STACKED_VERTICAL_OFFSET,
        IconSettingsKeys.KEY_ICON_STACKED_WEIGHT,
    )
    private val duoKeys: Set<String> = setOf(
        IconSettingsKeys.KEY_ICON_DUO_TOP_PERCENT,
        IconSettingsKeys.KEY_ICON_DUO_CELLULAR_DOTS,
        IconSettingsKeys.KEY_ICON_DUO_DUAL_DOTS,
        IconSettingsKeys.KEY_ICON_DUO_CLICK_EXPAND,
        IconSettingsKeys.KEY_ICON_DUO_EXPANDED,
        IconSettingsKeys.KEY_ICON_DUO_EXPANDED_SIGNAL_STYLE,
        IconSettingsKeys.KEY_ICON_DUO_SIZE,
        IconSettingsKeys.KEY_ICON_DUO_MARGIN_START,
        IconSettingsKeys.KEY_ICON_DUO_RING_SCALE,
        IconSettingsKeys.KEY_ICON_DUO_WIFI_SCALE,
        IconSettingsKeys.KEY_ICON_DUO_CELLULAR_SCALE,
        IconSettingsKeys.KEY_ICON_DUO_TYPE_SCALE,
        IconSettingsKeys.KEY_ICON_DUO_DOTS_SCALE,
        IconSettingsKeys.KEY_ICON_DUO_AIRPLANE_SCALE,
        IconSettingsKeys.KEY_ICON_DUO_BATTERY_SCALE,
        IconSettingsKeys.KEY_ICON_DUO_PERCENT_SCALE,
    )
    private val controlCenterKeys: Set<String> = setOf(
        IconSettingsKeys.KEY_ICON_HIDE_CARRIER_ONE,
        IconSettingsKeys.KEY_ICON_HIDE_CARRIER_TWO,
        IconSettingsKeys.KEY_ICON_CC_CARRIER_HIDING,
        IconSettingsKeys.KEY_ICON_HIDE_CARRIER_HD,
        IconSettingsKeys.KEY_ICON_HIDE_LS_CARRIER_ONE,
        IconSettingsKeys.KEY_ICON_HIDE_LS_CARRIER_TWO,
        SystemUiSettingsKeys.KEY_CC_CARRIER_LEFT,
        SystemUiSettingsKeys.KEY_CC_HIDE_DATE,
        SystemUiSettingsKeys.KEY_CC_NETWORK_FIRST_ROW,
        SystemUiSettingsKeys.KEY_CC_CARRIER_TWO_LINE,
        SystemUiSettingsKeys.KEY_CC_ICON_ROW_OVERRIDES,
        SystemUiSettingsKeys.KEY_CC_ICON_ROW_MODE,
        SystemUiSettingsKeys.KEY_CC_CARRIER_SHOW_NON_DATA_TYPE,
        SystemUiSettingsKeys.KEY_CC_CARRIER_SHOW_BADGE,
        SystemUiSettingsKeys.KEY_CC_CARRIER_BADGE_ONE,
        SystemUiSettingsKeys.KEY_CC_CARRIER_BADGE_TWO,
        SystemUiSettingsKeys.KEY_CC_PRIVACY_ENABLED,
        SystemUiSettingsKeys.KEY_CC_PRIVACY_CENTER,
        SystemUiSettingsKeys.KEY_CC_PRIVACY_BACKGROUND,
        SystemUiSettingsKeys.KEY_CC_PRIVACY_COLORED,
        SystemUiSettingsKeys.KEY_CC_PRIVACY_NAMES,
        SystemUiSettingsKeys.KEY_CC_PRIVACY_ALL_APPS,
        SystemUiSettingsKeys.KEY_CC_PRIVACY_ARROW,
        SystemUiSettingsKeys.KEY_CC_PRIVACY_DOT,
        SystemUiSettingsKeys.KEY_CC_PRIVACY_ICON_SIZE,
        SystemUiSettingsKeys.KEY_CC_PRIVACY_TEXT_SIZE,
        SystemUiSettingsKeys.KEY_CC_PRIVACY_OFFSET,
        IconSettingsKeys.KEY_ICON_PRIVACY_INDICATOR_MODE,
        IconSettingsKeys.KEY_ICON_PRIVACY_EXCLUDED_APPS,
        SystemUiSettingsKeys.KEY_CC_BATTERY_PERCENT_STYLE,
        SystemUiSettingsKeys.KEY_CC_ROTATION_LOCK_ICON,
    )
    private val airplaneLabelKeys: Set<String> = setOf(
        IconSettingsKeys.KEY_ICON_AIRPLANE_LABEL_CONTROL_CENTER,
        IconSettingsKeys.KEY_ICON_AIRPLANE_LABEL_NOTIFICATION,
        IconSettingsKeys.KEY_ICON_AIRPLANE_LABEL_KEYGUARD,
    )
    private val miscKeys: Set<String> = setOf(
        IconSettingsKeys.KEY_ICON_MIRROR_AIRPLANE,
        IconSettingsKeys.KEY_ICON_PANEL_TRANSITION,
    ) + airplaneLabelKeys + setOf(
        PlatformSettingsKeys.KEY_STATUSBAR_REGION_SAMPLING,
        PlatformSettingsKeys.KEY_STATUSBAR_NOTIFICATION_MAX,
        PlatformSettingsKeys.KEY_STATUSBAR_NOTIFICATION_ICON_MAX,
        IconSettingsKeys.KEY_ICON_NET_SPEED_LAYOUT,
        IconSettingsKeys.KEY_ICON_NET_SPEED_CONTENT,
        IconSettingsKeys.KEY_ICON_NET_SPEED_TEXT_SIZE,
        IconSettingsKeys.KEY_ICON_NET_SPEED_ROW_SPACING,
        IconSettingsKeys.KEY_ICON_NET_SPEED_WEIGHT,
        IconSettingsKeys.KEY_ICON_NET_SPEED_ARROW,
        IconSettingsKeys.KEY_ICON_NET_SPEED_PRECISION,
        IconSettingsKeys.KEY_ICON_NET_SPEED_UNIT,
        IconSettingsKeys.KEY_ICON_NET_SPEED_HIDE_SLOW,
        IconSettingsKeys.KEY_ICON_NET_SPEED_SLOW_THRESHOLD,
        IconSettingsKeys.KEY_ICON_NET_SPEED_INTERVAL,
    )
}
