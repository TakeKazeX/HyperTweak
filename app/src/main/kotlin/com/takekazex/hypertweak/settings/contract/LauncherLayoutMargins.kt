package com.takekazex.hypertweak.settings.contract

/**
 * Launcher layout offsets in logical pixels (dp), published to the native rule as one Int:
 * the workspace top offset in the low byte and the bottom area (Dock with its search button)
 * offset in the next byte, each a signed byte. 0 keeps the host layout.
 *
 * [top] moves the icon grid down when positive. [bottom] lifts the Dock and the search
 * button together when positive; negative values lower them, down to the screen edge
 * (the host's own Dock margin is about 32 dp on 801030308, so -32 is the floor).
 */
internal data class LauncherLayoutMargins(val top: Int = 0, val bottom: Int = 0) {
    init {
        require(top in TOP && bottom in BOTTOM) { "invalid launcher layout margins" }
    }

    fun pack(): Int = (top and 0xff) or ((bottom and 0xff) shl 8)

    companion object {
        val TOP = -48..120
        val BOTTOM = -32..96
        val DEFAULT = LauncherLayoutMargins()
        const val DEFAULT_PACKED = 0

        /** Null only for bits above the two bytes; a stored offset from a wider range is clamped. */
        fun unpack(value: Int): LauncherLayoutMargins? {
            if (value ushr 16 != 0) return null
            val top = (value and 0xff).toByte().toInt()
            val bottom = ((value ushr 8) and 0xff).toByte().toInt()
            return LauncherLayoutMargins(top.coerceIn(TOP), bottom.coerceIn(BOTTOM))
        }
    }
}
