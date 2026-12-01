package com.takekazex.hypertweak.hook.rules.systemui.icon.duo

import android.content.Context
import android.graphics.Picture
import com.takekazex.hypertweak.hook.Preferences
import com.takekazex.hypertweak.hook.rules.systemui.icon.HostIconBridge
import com.takekazex.hypertweak.hook.runtime.settings.hookSetting
import com.takekazex.hypertweak.presentation.icon.IconSvgRenderer
import com.takekazex.hypertweak.presentation.icon.IconSvgRepository
import com.takekazex.hypertweak.presentation.icon.duo.DuoContent
import com.takekazex.hypertweak.presentation.icon.duo.DuoSignalBars
import com.takekazex.hypertweak.presentation.icon.duo.SignalBarMorph
import com.takekazex.hypertweak.settings.contract.IconSettingsKeys
import com.takekazex.hypertweak.settings.contract.SignalSvgStyle
import com.takekazex.hypertweak.util.logging.DebugLog

// Published on settings acceptance; hook callbacks perform no storage reads.
private val settingIconStackedWeight by hookSetting(0f) { Preferences.iconConfig().float(IconSettingsKeys.KEY_ICON_STACKED_WEIGHT) }
private val settingSignalArtwork by hookSetting(SignalSvgStyle.HYPEROS3) {
    SignalSvgStyle.fromStored(Preferences.iconConfig().stacked.stackedSignalStyle)
}

internal fun prepareDuoSignalArtworkSettings() { settingIconStackedWeight; settingSignalArtwork }

/**
 * Signal documents and bounded AOD recordings; no host views or hook handles. The centre bars
 * use the selected artwork family; hand-over targets ([signalBars], [destinationSignal] and the
 * [rowMorph] target) stay HyperOS, the native control-center carrier signal.
 */
internal class DuoSignalArtwork {
    data class CellularSignalAssets(
        val style: SignalSvgStyle,
        val single: IconSvgRenderer.Document,
        val stacked: IconSvgRenderer.Document
    )
    private var cellularSignalAssets: CellularSignalAssets? = null
    private var nativeSingle: IconSvgRenderer.Document? = null
    private data class CellularPictureKey(val style: SignalSvgStyle, val levels: List<Int>, val weight: Float)
    private val cellularPictures = LinkedHashMap<CellularPictureKey, Picture>()

    /** Row split of the centre artwork, for the drawable's per-row crops. */
    val centerSplit: Float get() = settingSignalArtwork.stackedSplitFraction

    private fun repository(context: Context) = IconSvgRepository(
        context.createPackageContext(HostIconBridge.MODULE_PACKAGE, Context.CONTEXT_IGNORE_SECURITY))

    fun loadCellularSignalAssets(context: Context): CellularSignalAssets? {
        val style = settingSignalArtwork
        cellularSignalAssets?.takeIf { it.style == style }?.let { return it }
        return runCatching {
            val repository = repository(context)
            CellularSignalAssets(
                style = style,
                single = repository.loadSignalSingle(style).getOrThrow().document,
                stacked = repository.loadSignalStacked(style).getOrThrow().document
            ).also { cellularSignalAssets = it; rowMorphs.clear(); rowMorphWeight = null }
        }.onFailure { DebugLog.w(TAG, "cellular signal artwork unavailable style=$style", it) }
            .getOrNull()
    }

    private fun loadNativeSingle(context: Context): IconSvgRenderer.Document? {
        nativeSingle?.let { return it }
        return runCatching { repository(context).loadSignalSingle(SignalSvgStyle.HYPEROS3).getOrThrow().document }
            .onFailure { DebugLog.w(TAG, "native signal artwork unavailable", it) }
            .getOrNull()?.also { nativeSingle = it }
    }

    fun renderCellularSignal(context: Context, content: DuoContent): Picture? {
        if (content.airplaneMode || content.wifiLevel != null ||
            !content.hasCellularSignal) return null
        val levels = content.cellularSignalLevels.take(2)
        if (levels.isEmpty()) return null
        val key = CellularPictureKey(settingSignalArtwork, levels, settingIconStackedWeight)
        return synchronized(cellularPictures) {
            cellularPictures[key]?.let { return it }
            val assets = loadCellularSignalAssets(context)?.takeIf { it.style == key.style } ?: return null
            val picture = runCatching {
                IconSvgRenderer.signalPicture(if (levels.size > 1) assets.stacked else assets.single,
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
    fun destinationSignal(context: Context, level: Int): Picture? = synchronized(destinationPictures) {
        destinationPictures[level] ?: run {
            val single = loadNativeSingle(context) ?: return null
            runCatching { IconSvgRenderer.signalPicture(single, listOf(level)) }
                .onFailure { DebugLog.w(TAG, "destination signal recording failed", it) }
                .getOrNull()?.also { destinationPictures[level] = it }
        }
    }
    private var morphResolved = false
    private var morphBars: DuoSignalBars? = null
    fun signalBars(context: Context): DuoSignalBars? {
        if (!morphResolved) {
            val single = loadNativeSingle(context) ?: return null
            morphResolved = true
            morphBars = runCatching {
                DuoSignalBars.fromDocument(single)
            }.onFailure { DebugLog.w(TAG, "signal morph SVG contract unavailable", it) }.getOrNull()
        }
        return morphBars
    }

    // A dual-SIM ring can hand off one Wi-Fi dot row. Reconcile and handover request both
    // shapes in the same frame; a single last-key cache reparsed every contour on each switch.
    private var rowMorphWeight: Float? = null
    private val rowMorphs = HashMap<Int, List<SignalBarMorph>>()
    fun rowMorph(context: Context, row: Int, rows: Int): SignalBarMorph? {
        if (rows !in 1..2 || row !in 0 until rows) return null
        val assets = loadCellularSignalAssets(context) ?: return null
        val target = loadNativeSingle(context) ?: return null
        val weight = settingIconStackedWeight
        if (rowMorphWeight != weight) {
            rowMorphWeight = weight
            rowMorphs.clear()
        }
        return rowMorphs.getOrPut(rows) {
            runCatching { (0 until rows).map { index ->
                SignalBarMorph.create(
                    if (rows > 1) assets.stacked else assets.single, target, index, rows,
                    assets.style.stackedSplitFraction, weight)
            } }.onFailure { DebugLog.w(TAG, "cellular row morph unavailable", it) }.getOrDefault(emptyList())
        }.getOrNull(row)
    }

    fun retire() { rowMorphWeight = null; rowMorphs.clear(); morphResolved = false; morphBars = null; cellularSignalAssets = null; nativeSingle = null; cellularPictures.clear(); destinationPictures.clear() }
    private companion object { const val TAG = "DuoSignal" }
}
