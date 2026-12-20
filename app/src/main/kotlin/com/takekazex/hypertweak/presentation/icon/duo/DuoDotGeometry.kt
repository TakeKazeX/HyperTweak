package com.takekazex.hypertweak.presentation.icon.duo

import kotlin.math.cos
import kotlin.math.sin

/** The dots complete the missing sector of the same ring, in the combined layout. */
internal object DuoDotGeometry {
    val radius = 19f
    private fun angle(index: Int) = (index - 1.5) * 7.0 / 19.0
    val x = FloatArray(4) { DuoScene.MID + radius * sin(angle(it)).toFloat() }
    val y = FloatArray(4) { DuoScene.MID + radius * cos(angle(it)).toFloat() }
}
