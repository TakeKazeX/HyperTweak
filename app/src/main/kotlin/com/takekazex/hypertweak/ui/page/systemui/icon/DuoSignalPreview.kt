package com.takekazex.hypertweak.ui.page.systemui.icon

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import com.takekazex.hypertweak.settings.contract.SignalSvgStyle
import com.takekazex.hypertweak.presentation.icon.IconSvgRepository
import com.takekazex.hypertweak.presentation.icon.IconSvgRenderer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.presentation.icon.duo.DuoBattery
import com.takekazex.hypertweak.presentation.icon.duo.DuoContent
import com.takekazex.hypertweak.presentation.icon.duo.DuoDrawable
import com.takekazex.hypertweak.presentation.icon.duo.DuoSignalRow
import com.takekazex.hypertweak.presentation.icon.duo.DuoSizes
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Uses the production drawable, so settings previews cannot silently diverge from its geometry. */
@Composable
internal fun DuoSignalPreview(small5GaEnabled: Boolean = false, sizes: DuoSizes = DuoSizes(), mirrorAirplane: Boolean = false,
    topPercent: Boolean = false, dualDots: Boolean = false, cellularDots: Boolean = false,
    artworkStyle: SignalSvgStyle = SignalSvgStyle.HYPEROS3,
    typography: com.takekazex.hypertweak.settings.contract.MobileTypeTypography = com.takekazex.hypertweak.settings.contract.MobileTypeTypography()) {
    val foreground = MiuixTheme.colorScheme.onSurface.toArgb()
    val description = stringResource(R.string.icon_duo_preview)
    val context = LocalContext.current
    val artwork = remember(context, artworkStyle) {
        val repository = IconSvgRepository(context)
        repository.loadSignalSingle(artworkStyle).getOrNull()?.document to repository.loadSignalStacked(artworkStyle).getOrNull()?.document
    }
    val icons = remember(context, small5GaEnabled, artwork, sizes, mirrorAirplane, topPercent, dualDots, cellularDots, typography) {
        listOf(
            DuoContent(DuoBattery(100, false, false), 4, null, 4, false, false,
                cellularSignalRows = listOf(DuoSignalRow(1, 0, 4), DuoSignalRow(2, 1, 2)), activeDataSubId = 1),
            DuoContent(DuoBattery(65, true, false), null, "5G", 3, false, false, cellularSignalLevels = listOf(3, 2)),
            DuoContent(DuoBattery(15, false, false), null, "4G", 2, false, false),
            DuoContent(DuoBattery(45, false, true), null, "5GA", 4, false, false),
            DuoContent(DuoBattery(75, false, false), null, null, 0, false, false, airplaneMode = true)
        ).map { state ->
            DuoDrawable(context).apply {
                showTopPercent = topPercent
                dualSignalDots = dualDots
                dualCenterDots = cellularDots
                this.mirrorAirplane = mirrorAirplane
                this.sizes = sizes
                this.small5GaEnabled = small5GaEnabled
                content = state.copy(typography = typography)
                val document = if (state.cellularSignalLevels.size > 1) artwork.second else artwork.first
                cellularSignalPicture = document?.let { IconSvgRenderer.signalPicture(it, state.cellularSignalLevels) }
                cellularSignalSplit = artworkStyle.stackedSplitFraction
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { contentDescription = description }) {
        icons.forEach { drawable ->
            Canvas(Modifier.weight(1f).height(52.dp).padding(8.dp)) {
                drawable.foreground = foreground
                drawable.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                drawIntoCanvas { drawable.draw(it.nativeCanvas) }
            }
        }
    }
}
