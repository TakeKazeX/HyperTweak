package com.takekazex.hypertweak.hook.rules.systemui.icon.duo

import android.graphics.Picture
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.presentation.icon.SignalArtwork
import com.takekazex.hypertweak.presentation.icon.SignalArtworkRenderer
import com.takekazex.hypertweak.presentation.icon.SignalBarArtwork
import com.takekazex.hypertweak.presentation.icon.duo.DuoContent
import com.takekazex.hypertweak.presentation.icon.duo.DuoSignalBars
import com.takekazex.hypertweak.presentation.icon.duo.SignalBarMorph
import com.takekazex.hypertweak.settings.contract.IconSettingsKeys
import com.takekazex.hypertweak.settings.contract.SignalArtworkStyle
import com.takekazex.hypertweak.util.logging.DebugLog

// Published on settings acceptance; hook callbacks perform no storage reads.
private val settingIconStackedWeight by hookSetting(0f) { Preferences.iconConfig().float(IconSettingsKeys.KEY_ICON_STACKED_WEIGHT) }
private val settingSignalArtwork by hookSetting(SignalArtworkStyle.HYPEROS3) {
    SignalArtworkStyle.fromStored(Preferences.iconConfig().stacked.stackedSignalStyle)
}

internal fun prepareDuoSignalArtworkSettings() { settingIconStackedWeight; settingSignalArtwork }

/**
 * Generated signal artwork and bounded AOD recordings; no host views or hook handles. The centre
 * bars use the selected artwork family; hand-over targets ([signalBars], [destinationSignal] and
 * the [rowMorph] target) stay HyperOS, the native control-center carrier signal.
 */
internal class DuoSignalArtwork {
    private class CellularSignalAssets(
        val style: SignalArtworkStyle,
        val single: SignalArtwork,
        val stacked: SignalArtwork
    )
    private var cellularSignalAssets: CellularSignalAssets? = null
    private val nativeSingle: SignalArtwork by lazy { SignalBarArtwork.single(SignalArtworkStyle.HYPEROS3) }
    private data class CellularPictureKey(val style: SignalArtworkStyle, val levels: List<Int>, val weight: Float)
    private val cellularPictures = LinkedHashMap<CellularPictureKey, Picture>()

    /** Row split of the centre artwork, for the drawable's per-row crops. */
    val centerSplit: Float get() = settingSignalArtwork.stackedSplitFraction

    private fun cellularSignalAssets(): CellularSignalAssets? {
        val style = settingSignalArtwork
        cellularSignalAssets?.takeIf { it.style == style }?.let { return it }
        return runCatching {
            CellularSignalAssets(style, SignalBarArtwork.single(style), SignalBarArtwork.stacked(style))
                .also { cellularSignalAssets = it; rowMorphs.clear(); rowMorphWeight = null }
        }.onFailure { DebugLog.w(TAG, "cellular signal artwork unavailable style=$style", it) }
            .getOrNull()
    }

    fun renderCellularSignal(content: DuoContent): Picture? {
        if (content.airplaneMode || content.wifiLevel != null ||
            !content.hasCellularSignal) return null
        val levels = content.cellularSignalLevels.take(2)
        if (levels.isEmpty()) return null
        val key = CellularPictureKey(settingSignalArtwork, levels, settingIconStackedWeight)
        return synchronized(cellularPictures) {
            cellularPictures[key]?.let { return it }
            val assets = cellularSignalAssets()?.takeIf { it.style == key.style } ?: return null
            val picture = runCatching {
                SignalArtworkRenderer.signalPicture(if (levels.size > 1) assets.stacked else assets.single,
                    levels, weight = key.weight)
            }.onFailure { DebugLog.w(TAG, "cellular signal vector recording failed", it) }
                .getOrNull() ?: return null
            // Reuse the recording through pre-draw and panel callbacks. A new Picture would
            // also defeat the view's identity check and invalidate the same icon again.
            if (cellularPictures.size >= 32) cellularPictures.remove(cellularPictures.keys.first())
            cellularPictures[key] = picture
            picture
        }
    }
    /** Dot hand-off endpoint recordings are immutable per level; a drag requests them per frame. */
    private val destinationPictures = HashMap<Int, Picture>()
    fun destinationSignal(level: Int): Picture? = synchronized(destinationPictures) {
        destinationPictures[level] ?: runCatching { SignalArtworkRenderer.signalPicture(nativeSingle, listOf(level)) }
            .onFailure { DebugLog.w(TAG, "destination signal recording failed", it) }
            .getOrNull()?.also { destinationPictures[level] = it }
    }
    private var morphResolved = false
    private var morphBars: DuoSignalBars? = null
    fun signalBars(): DuoSignalBars? {
        if (!morphResolved) {
            morphResolved = true
            morphBars = runCatching {
                DuoSignalBars.fromArtwork(nativeSingle)
            }.onFailure { DebugLog.w(TAG, "signal morph contour contract unavailable", it) }.getOrNull()
        }
        return morphBars
    }

    // A dual-SIM ring can hand off one Wi-Fi dot row. Reconcile and handover request both
    // shapes in the same frame; a single last-key cache rebuilt every contour on each switch.
    private var rowMorphWeight: Float? = null
    private val rowMorphs = HashMap<Int, List<SignalBarMorph>>()
    fun rowMorph(row: Int, rows: Int): SignalBarMorph? {
        if (rows !in 1..2 || row !in 0 until rows) return null
        val assets = cellularSignalAssets() ?: return null
        val weight = settingIconStackedWeight
        if (rowMorphWeight != weight) {
            rowMorphWeight = weight
            rowMorphs.clear()
        }
        return rowMorphs.getOrPut(rows) {
            runCatching { (0 until rows).map { index ->
                SignalBarMorph.create(
                    if (rows > 1) assets.stacked else assets.single, nativeSingle, index, rows,
                    assets.style.stackedSplitFraction, weight)
            } }.onFailure { DebugLog.w(TAG, "cellular row morph unavailable", it) }.getOrDefault(emptyList())
        }.getOrNull(row)
    }

    fun retire() { rowMorphWeight = null; rowMorphs.clear(); morphResolved = false; morphBars = null; cellularSignalAssets = null; cellularPictures.clear(); destinationPictures.clear() }
    private companion object { const val TAG = "DuoSignal" }
}
