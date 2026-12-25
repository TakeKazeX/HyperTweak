package com.takekazex.hypertweak.presentation.icon

import com.takekazex.hypertweak.settings.contract.NetworkSpeedOptions
import java.util.Locale

/** One formatted speed. [idle] is true when the shown number is zero. */
internal data class NetworkSpeedText(val number: String, val unit: String, val idle: Boolean) {
    companion object {
        /** Same scaling as the host: KB up to 999, MB above. */
        fun of(bytesPerSecond: Long, options: NetworkSpeedOptions): NetworkSpeedText {
            val kilo = bytesPerSecond / 1024f
            val mega = kilo > 999f
            val value = if (mega) kilo / 1024f else kilo
            val digits = when {
                value < 10f -> options.precision.small
                value < 100f -> options.precision.medium
                else -> 0
            }
            val number = "%.${digits}f".format(Locale.ROOT, value)
            return NetworkSpeedText(number, (if (mega) "M" else "K") + options.unit.suffix, number.none { it in '1'..'9' })
        }
    }
}
