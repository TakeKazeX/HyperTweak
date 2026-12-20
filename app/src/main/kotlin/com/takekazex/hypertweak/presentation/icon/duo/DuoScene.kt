package com.takekazex.hypertweak.presentation.icon.duo

/** A single 47 pt coordinate system for drawing, cropping and handover. */
internal class DuoScene private constructor(
    val center: Center, val footer: Footer, val rows: List<DuoSignalRow>,
    val smallWifi: Boolean, val airplaneY: Float, val header: Boolean
) {
    enum class Center { WIFI, BARS, DOTS, BATTERY, BOLT, HOST, LABEL, AIRPLANE, EMPTY }
    enum class Footer { DOTS, TYPE, AIRPLANE, NUMBER, NONE }

    val wifiY = if (smallWifi) 13f + 15.333f / 2 else 15.333f + 8f
    val centerDots get() = center == Center.DOTS

    fun dotX(i: Int, sizes: DuoSizes) = when {
        centerDots -> MID + (i - 1.5f) * 5.33f * sizes.cellular
        rows.size == 1 -> DuoDotGeometry.x[i]
        else -> MID + (i - 1.5f) * 5f
    }
    fun dotY(i: Int, row: Int, sizes: DuoSizes) = when {
        centerDots -> 22.33f + (row - .5f) * 5.33f * sizes.cellular
        rows.size == 1 -> DuoDotGeometry.y[i]
        else -> 34f + row * 5f
    }
    fun radius(sizes: DuoSizes) = when {
        centerDots -> 1.665f * sizes.cellular * sizes.dots.coerceAtMost(1.2f)
        rows.size == 1 -> 2f * sizes.dots
        else -> 1.665f * sizes.dots.coerceAtMost(1.2f)
    }

    companion object {
        const val SIDE = 47f
        const val MID = SIDE / 2
        const val TYPE_Y = 37.5f

        fun resolve(state: DuoContent, powerOnly: Boolean, networkOnly: Boolean, indicators: Boolean,
                    dualCenter: Boolean, dualWifi: Boolean): DuoScene {
            val wifi = state.wifiLevelToDraw != null
            val flight = state.airplaneMode
            val center = when {
                powerOnly && !indicators -> Center.HOST
                powerOnly && state.battery.charging -> Center.BOLT
                powerOnly -> Center.BATTERY
                wifi -> Center.WIFI
                networkOnly && flight -> Center.AIRPLANE
                networkOnly && state.wifiLevel == null -> Center.LABEL
                !state.hasCellularSignal -> Center.EMPTY
                dualCenter && state.cellularSignalLevels.size > 1 -> Center.DOTS
                else -> Center.BARS
            }
            val footer = when {
                powerOnly && indicators -> Footer.NUMBER
                powerOnly || networkOnly -> Footer.NONE
                flight -> Footer.AIRPLANE
                state.wifiLevel != null -> Footer.DOTS
                state.hasCellularSignal && state.networkLabel != null -> Footer.TYPE
                else -> Footer.NONE
            }
            val rows = when {
                center == Center.DOTS -> state.cellularSignalRows.take(2).ifEmpty {
                    state.cellularSignalLevels.take(2).mapIndexed { i, level -> DuoSignalRow(-1 - i, i, level) }
                }
                footer == Footer.DOTS -> DuoPolicy.dotRows(state, dualWifi)
                else -> emptyList()
            }
            return DuoScene(center, footer, rows, flight || rows.size > 1,
                if (wifi) 13f + 15.333f + 1f + 7.167f else 30f + 7.167f,
                indicators && !powerOnly && !networkOnly)
        }
    }
}
