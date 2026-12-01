package com.takekazex.hypertweak.presentation.icon.duo

import com.takekazex.hypertweak.presentation.icon.MobileSignalKind
import com.takekazex.hypertweak.presentation.icon.MobileSignalState

/** Unknown inputs stay unknown: a disconnected collector must never produce a plausible icon. */
data class DuoBattery(val percent: Int, val charging: Boolean, val powerSave: Boolean,
    val performanceColor: Int? = null) {
    val tone: BatteryTone
        get() = when {
            charging -> BatteryTone.CHARGING
            powerSave -> BatteryTone.POWER_SAVE
            performanceColor != null -> BatteryTone.PERFORMANCE
            percent <= 19 -> BatteryTone.LOW
            else -> BatteryTone.NORMAL
        }
}

enum class BatteryTone { NORMAL, CHARGING, LOW, POWER_SAVE, PERFORMANCE }
enum class DuoTransport { UNKNOWN, NONE, WIFI, CELLULAR, VPN, OTHER }
enum class DuoSurface { HOME, KEYGUARD, COLLAPSED_PROXY, EXPANDED, UNSUPPORTED }
enum class DuoExpandedStyle { KEEP_DUO, RESTORE_NATIVE }
internal enum class DuoNetworkDestination { NONE, NATIVE, CARRIER }

data class DuoNetwork(
    val transport: DuoTransport = DuoTransport.UNKNOWN,
    val validated: Boolean = false,
    val wifiLevel: Int? = null,
    val wifiDefault: Boolean? = null
)

data class DuoContent(
    val battery: DuoBattery,
    val wifiLevel: Int?,
    val networkLabel: String?,
    val mobileLevel: Int,
    val noService: Boolean,
    val noInternet: Boolean,
    val airplaneMode: Boolean = false,
    /** Ordered per-SIM levels for the single or stacked cellular glyph. */
    val cellularSignalLevels: List<Int> = listOf(mobileLevel),
    val cellularSignalRows: List<DuoSignalRow> = emptyList(),
    val activeDataSubId: Int? = null,
    val wifiGlyphVisible: Boolean = true,
    val typography: com.takekazex.hypertweak.settings.contract.MobileTypeTypography = com.takekazex.hypertweak.settings.contract.MobileTypeTypography()
) {
    val wifiLevelToDraw: Int? get() = wifiLevel.takeIf { wifiGlyphVisible }
    val hasCellularSignal: Boolean get() = !airplaneMode && wifiLevel == null && cellularSignalLevels.isNotEmpty()
}

object DuoPolicy {
    /** The dot and handoff renderers consume the same per-subscription rows. */
    fun dotRows(state: DuoContent?, dual: Boolean): List<DuoSignalRow> {
        if (state == null || state.airplaneMode || state.wifiLevel == null) return emptyList()
        // A device without a SIM has no cellular row to mirror; the Wi-Fi ring alone is complete.
        if (state.cellularSignalRows.isEmpty() && state.cellularSignalLevels.isEmpty()) return emptyList()
        if (dual && state.cellularSignalRows.size > 1) return state.cellularSignalRows.take(2)
        val level = if (state.noService) -1 else state.mobileLevel
        val rows = state.cellularSignalRows
        val active = rows.firstOrNull { it.subId == state.activeDataSubId }
        val dotRow = active?.copy(level = level) ?: rows.firstOrNull()
            ?: DuoSignalRow(state.activeDataSubId ?: -1, -1, level)
        return listOf(dotRow)
    }

    internal fun applyVisibility(content: DuoContent, hiddenSimIds: Set<Int>, hideWifi: Boolean): DuoContent {
        val rows = content.cellularSignalRows.filterNot { it.subId in hiddenSimIds }
        val levels = if (content.cellularSignalRows.isEmpty()) {
            content.cellularSignalLevels.takeUnless { content.activeDataSubId in hiddenSimIds }.orEmpty()
        } else rows.map { it.level }
        // A hidden connected Wi-Fi leaves the centre to the cellular signal it shows off Wi-Fi.
        // Airplane mode keeps its empty centre, and without a visible SIM the centre stays blank.
        val wifiAsCellular = hideWifi && content.wifiLevel != null && !content.airplaneMode && levels.isNotEmpty()
        return content.copy(
            wifiLevel = content.wifiLevel.takeUnless { wifiAsCellular },
            wifiGlyphVisible = !hideWifi || wifiAsCellular,
            networkLabel = content.networkLabel.takeUnless { content.activeDataSubId in hiddenSimIds },
            cellularSignalRows = rows,
            cellularSignalLevels = levels
        )
    }

    fun leadingPercent(surface: DuoSurface, style: DuoExpandedStyle, requested: Boolean): Boolean =
        requested && style != DuoExpandedStyle.KEEP_DUO &&
            (surface == DuoSurface.COLLAPSED_PROXY || surface == DuoSurface.EXPANDED)

    fun replaces(surface: DuoSurface, expandedStyle: DuoExpandedStyle): Boolean = when (surface) {
        DuoSurface.HOME, DuoSurface.KEYGUARD, DuoSurface.COLLAPSED_PROXY -> true
        // The explicit "keep Duo" choice retains only the expanded battery ring. Network state
        // returns to the native status row or the carrier block that already owns that container.
        DuoSurface.EXPANDED -> expandedStyle == DuoExpandedStyle.KEEP_DUO
        DuoSurface.UNSUPPORTED -> false
    }

    /** Expanded network state returns to its owner whichever expanded style is selected. */
    internal fun networkDestination(carrierOwnsNetwork: Boolean): DuoNetworkDestination = if (carrierOwnsNetwork) DuoNetworkDestination.CARRIER
        else DuoNetworkDestination.NATIVE

    /**
     * Unknown, satellite and unsupported subscription states still fall back to native. Airplane
     * mode is different: it is a complete state by itself and renders the aircraft inside Duo,
     * even when there is no active subscription to inspect.
     */
    fun content(battery: DuoBattery?, mobile: MobileSignalState, network: DuoNetwork,
                dataFirst: Boolean = false, showTypeWhenDisconnected: Boolean = false,
                slotOf: (Int) -> Int = { -1 }): DuoContent? {
        if (battery == null || battery.percent !in 0..100) return null
        if (mobile.airplaneMode) {
            return DuoContent(
                battery = battery,
                wifiLevel = network.wifiLevel?.takeIf { it in 0..4 },
                networkLabel = null,
                mobileLevel = 0,
                noService = false,
                noInternet = false,
                airplaneMode = true
            )
        }
        val offline = network.transport == DuoTransport.NONE
        val dataSub = mobile.subscriptions[mobile.activeDataSubId]
        val sub = dataSub ?: if (offline) mobile.rows.firstOrNull { it.supportsReplacement } else null
        if (sub == null || sub.subId !in mobile.subscriptionOrder || !sub.supportsReplacement) {
            // A device with no SIM (or with the active subscription removed) still owns the
            // combined surface: the battery ring and Wi-Fi state are complete without a cellular
            // row. Unknown/satellite/unsupported subscriptions keep the native cluster.
            if (mobile.subscriptionOrder.isNotEmpty()) return null
            val wifi = network.transport == DuoTransport.WIFI ||
                (network.transport == DuoTransport.VPN && network.wifiDefault == true)
            val wifiLevel = if (wifi) network.wifiLevel?.takeIf { it in 0..4 } else null
            if (!wifi && network.transport !in setOf(DuoTransport.NONE, DuoTransport.UNKNOWN)) return null
            return DuoContent(
                battery = battery,
                wifiLevel = wifiLevel,
                networkLabel = null,
                mobileLevel = 0,
                noService = true,
                noInternet = (wifi && !network.validated) || network.transport == DuoTransport.NONE,
                cellularSignalLevels = emptyList(),
                cellularSignalRows = emptyList()
            )
        }
        if (sub.inService == null) return null
        // A connected Wi-Fi radio is not necessarily the default route. Only use the host
        // isDefault signal to resolve an opaque VPN; explicit default transport always wins.
        val wifi = network.transport == DuoTransport.WIFI ||
            (network.transport == DuoTransport.VPN && network.wifiDefault == true)
        val wifiLevel = if (wifi) network.wifiLevel?.takeIf { it in 0..4 } ?: return null else null
        val noService = sub.kind == MobileSignalKind.NO_SERVICE
        val cellular = sub.dataConnected == true && (network.transport == DuoTransport.CELLULAR ||
            (network.transport == DuoTransport.VPN && network.wifiDefault == false))
        val retainedType = showTypeWhenDisconnected && !wifi && dataSub === sub &&
            sub.kind == MobileSignalKind.CELLULAR && sub.inService == true && sub.dataConnected == false
        val label = if (cellular || retainedType) {
            // Only render bounded, host-provided labels; don't invent 5G from radio strength.
            val hostLabel = sub.networkType?.trim()?.takeIf {
                it.isNotEmpty() && it.length <= 8 && it.none(Char::isISOControl)
            }
            if (hostLabel == null && cellular && network.validated) return null
            hostLabel
        } else null
        val noDefaultNetwork = network.transport == DuoTransport.NONE ||
            (!wifi && network.transport == DuoTransport.CELLULAR && sub.dataConnected == false)
        // Losing an internet route does not change the SIM's radio strength.
        if (!wifi && label == null && !noService && !noDefaultNetwork &&
            !(cellular && !network.validated)) return null
        // Match the host's single/stacked signal family. Unknown and satellite rows are omitted;
        // more than two rows cannot be represented faithfully by the Duo glyph.
        if (mobile.rows.size > MobileSignalState.MAX_RENDER_ROWS) return null
        val signalRows = DuoSignalRows.ordered(mobile.rows.asSequence()
            .filter { it.originalVisible && it.supportsReplacement }
            .map { DuoSignalRow(it.subId, slotOf(it.subId), it.renderLevel) }
            .toList(), mobile.activeDataSubId, dataFirst)
        val noInternet = (!network.validated && (wifi || cellular)) || noDefaultNetwork
        return DuoContent(
            battery, wifiLevel, label, sub.normalizedLevel,
            noService, noInternet,
            cellularSignalLevels = signalRows.map { it.level },
            cellularSignalRows = signalRows,
            activeDataSubId = sub.subId
        )
    }
}
