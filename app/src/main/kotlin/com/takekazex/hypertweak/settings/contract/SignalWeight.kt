package com.takekazex.hypertweak.settings.contract

/** Built-in 20-unit stacked art has a 1.35-unit row gap; keep at least 0.45 at maximum. */
object SignalWeight {
    fun normalize(value: Float): Float = value.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f

    /** Round-join stroke, in artwork units, that expands each stacked bar's filled contour. */
    fun strokeWidth(value: Float): Float = normalize(value) * 0.9f
}
