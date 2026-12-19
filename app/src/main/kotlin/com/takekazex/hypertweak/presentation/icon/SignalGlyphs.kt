package com.takekazex.hypertweak.presentation.icon

import android.graphics.Picture
import com.takekazex.hypertweak.settings.contract.SignalArtworkStyle

/** Shared geometry for a selected style. Each artwork owns its bounded picture cache. */
internal class SignalGlyphs(val style: SignalArtworkStyle, val extraGap: Float = 0f) {
    val single = SignalBarArtwork.single(style, extraGap)
    val stacked = SignalBarArtwork.stacked(style, extraGap)
    val split get() = stacked.splitFraction

    fun artwork(rows: Int) = if (rows == 1) single else stacked

    fun picture(levels: List<Int>, weight: Float = 0f): Picture =
        SignalArtworkRenderer.signalPicture(artwork(levels.size), levels, weight = weight)

    companion object {
        val default by lazy { SignalGlyphs(SignalArtworkStyle.HYPEROS3) }
    }
}
