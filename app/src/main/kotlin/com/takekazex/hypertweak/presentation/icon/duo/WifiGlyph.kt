package com.takekazex.hypertweak.presentation.icon.duo

import android.graphics.Canvas
import android.graphics.Paint

/** SystemStatusUI variable symbol, ordered from centre to outer arc. */
internal object WifiGlyph {
    /** Unlit layers of `wifi.statusbar.combined` peak at alpha 77/255. */
    private const val UNLIT_ALPHA = .30f

    fun draw(canvas: Canvas, paint: Paint, level: Int, color: Int, opacity: Int, small: Boolean) {
        val layers = if (small) DuoGlyphs.smallWifi else DuoGlyphs.wifi
        layers.forEachIndexed { index, path ->
            DuoGlyphs.draw(canvas, paint, path, DuoScene.MID, DuoScene.MID, 1f, color,
                if (level > index) opacity else (opacity * UNLIT_ALPHA).toInt())
        }
    }
}
