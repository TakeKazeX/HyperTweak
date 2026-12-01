package com.takekazex.hypertweak.presentation.icon.duo

import androidx.core.graphics.PathParser
import com.takekazex.hypertweak.presentation.icon.SignalArtwork
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

data class DuoMorphDot(val x: Float, val y: Float, val radius: Float, val alpha: Float)

/** An exact, validated four-bar signal endpoint, paired with circles of the same path topology. */
class DuoSignalBars private constructor(val left: Float, val top: Float, val width: Float, val height: Float,
                                       val bars: List<Array<PathParser.PathDataNode>>) {
    companion object {
        private const val TYPES = "MCCCHCCCVCCCHCCCVZ"
        // Three 30-degree cubics per quadrant preserve a circular starting silhouette.
        val circle: List<FloatArray> = buildList {
            add(floatArrayOf(-1f, 0f))
            val step = Math.PI / 6.0
            val k = 4.0 / 3.0 * tan(step / 4.0)
            repeat(4) { quadrant ->
                repeat(3) { segment ->
                    val a = Math.PI + quadrant * Math.PI / 2.0 + segment * step
                    val b = a + step
                    add(floatArrayOf((cos(a) - k * sin(a)).toFloat(), (sin(a) + k * cos(a)).toFloat(),
                        (cos(b) + k * sin(b)).toFloat(), (sin(b) - k * cos(b)).toFloat(),
                        cos(b).toFloat(), sin(b).toFloat()))
                }
                add(floatArrayOf(0f)) // Collapsed H/V segments become the straight bar edges.
            }
            add(floatArrayOf())
        }

        fun fromArtwork(artwork: SignalArtwork): DuoSignalBars {
            require(artwork.rows.size == 1) { "Four independent signal paths required" }
            val bars = artwork.rows[0].mapIndexed { index, data ->
                val nodes = PathParser.createNodesFromPathData(data)
                require(nodes.size == TYPES.length) { "Signal bar topology changed: ${index + 1}" }
                nodes.forEachIndexed { i, node ->
                    require(node.type == TYPES[i] && node.params.size == circle[i].size && node.params.all { it.isFinite() }) {
                        "Signal bar commands changed: ${index + 1}"
                    }
                }
                nodes
            }
            val box = artwork.viewBox
            return DuoSignalBars(box.left, box.top, box.width(), box.height(), bars)
        }
    }
}

data class DuoDotMorph(val dots: List<DuoMorphDot>, val target: DuoSignalBars, val level: Int)
