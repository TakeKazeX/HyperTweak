package com.takekazex.hypertweak.presentation.icon

import android.graphics.Picture
import com.takekazex.hypertweak.settings.contract.SignalArtworkStyle

/** Shared geometry for a selected style. Each artwork owns its bounded picture cache. */
internal class SignalGlyphs private constructor(
    val style: SignalArtworkStyle, val extraGap: Float, val single: SignalArtwork
) {
    constructor(style: SignalArtworkStyle, extraGap: Float = 0f) :
        this(style, extraGap, SignalBarArtwork.single(style, extraGap))

    val stacked = SignalBarArtwork.stacked(style, extraGap)
    val split get() = stacked.splitFraction

    fun artwork(rows: Int) = if (rows == 1) single else stacked

    fun picture(levels: List<Int>, weight: Float = 0f): Picture =
        SignalArtworkRenderer.signalPicture(artwork(levels.size), levels, weight = weight)

    companion object {
        fun duo(style: SignalArtworkStyle) = if (style == SignalArtworkStyle.HYPEROS3)
            duoDefault else SignalGlyphs(style)

        val duoDefault by lazy { SignalGlyphs(SignalArtworkStyle.HYPEROS3, 0f, SignalBarArtwork.duoSingle()) }
        val default by lazy { SignalGlyphs(SignalArtworkStyle.HYPEROS3) }
    }
}
