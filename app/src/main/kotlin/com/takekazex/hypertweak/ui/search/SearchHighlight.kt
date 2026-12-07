package com.takekazex.hypertweak.ui.search

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalResources
import com.takekazex.hypertweak.ui.page.Route
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Current navigation route of the enclosing page, set by [com.takekazex.hypertweak.ui.navigation.routeEntry]. */
internal val LocalCurrentRoute = staticCompositionLocalOf<Route?> { null }

/** Current tab index within a tabbed page or the main pager (-1 outside tabbed containers). */
internal val LocalCurrentTab = staticCompositionLocalOf { -1 }

/** Whether the enclosing tab (main pager or in-page tab pager) is currently settled and visible. */
internal val LocalIsActiveTab = compositionLocalOf { true }

/** Title of the enclosing [com.takekazex.hypertweak.ui.chrome.AppSection], if any. */
internal val LocalCurrentSectionTitle = compositionLocalOf<String?> { null }

/** Scroll/highlight coordinator for the enclosing scrollable page or tab. */
internal val LocalSearchHighlightController = staticCompositionLocalOf<SearchHighlightController?> { null }

internal data class RowAnchorKey(val title: String, val section: String?)

internal data class HighlightSelection(
    val requestId: Long,
    val title: String?,
    val section: String?,
)

/**
 * Tracks row and section layout coordinates in plain maps (no snapshot invalidation on scroll)
 * and drives the active row/section highlight after a search jump.
 */
internal class SearchHighlightController {
    var viewportCoords: LayoutCoordinates? = null
    private val rowAnchors = HashMap<RowAnchorKey, LayoutCoordinates>()
    private val sectionAnchors = HashMap<String, LayoutCoordinates>()

    var activeHighlight by mutableStateOf<HighlightSelection?>(null)

    fun registerRow(key: RowAnchorKey, coords: LayoutCoordinates) {
        rowAnchors[key] = coords
    }

    fun unregisterRow(key: RowAnchorKey) {
        rowAnchors.remove(key)
    }

    fun registerSection(title: String, coords: LayoutCoordinates) {
        sectionAnchors[title] = coords
    }

    fun unregisterSection(title: String) {
        sectionAnchors.remove(title)
    }

    fun findRow(title: String, section: String?): LayoutCoordinates? {
        val exact = rowAnchors[RowAnchorKey(title, section)]?.takeIf { it.isAttached }
        if (exact != null) return exact
        if (!section.isNullOrEmpty()) {
            // Fall back to any matching title on this page if section metadata was omitted or differs.
            return rowAnchors.entries.firstOrNull { (k, v) -> k.title == title && v.isAttached }?.value
        }
        return rowAnchors.entries.firstOrNull { (k, v) -> k.title == title && v.isAttached }?.value
    }

    fun findSection(title: String): LayoutCoordinates? =
        sectionAnchors[title]?.takeIf { it.isAttached }

    fun matchesRow(title: String, section: String?): Long? {
        val current = activeHighlight ?: return null
        if (current.title == null || current.title != title) return null
        if (!current.section.isNullOrEmpty() && section != null && current.section != section) {
            // If an exact section match exists in the registry, let only that row highlight.
            if (rowAnchors[RowAnchorKey(title, current.section)]?.isAttached == true) return null
        }
        return current.requestId
    }

    fun matchesSection(title: String): Long? {
        val current = activeHighlight ?: return null
        if (current.title != null) return null
        return if (current.section == title) current.requestId else null
    }
}

private const val ROW_WAIT_TIMEOUT_NS = 300_000_000L
private const val POST_SCROLL_BEAT_MS = 120L
private const val HIGHLIGHT_TOTAL_MS = 1900L

/**
 * Observes [SearchLanding.pendingTarget] for a [ScrollState]-backed page or tab, smoothly scrolls
 * the matched row into the visible viewport while syncing the collapsing top bar, then triggers
 * a highlight pulse on that row (or falls back to its enclosing section if the row is hidden).
 */
@Composable
internal fun SearchScrollEffect(
    controller: SearchHighlightController,
    scrollState: ScrollState,
    scrollBehavior: ScrollBehavior,
    topPaddingPx: () -> Float,
    bottomPaddingPx: () -> Float,
    isActiveTab: Boolean = LocalIsActiveTab.current,
) {
    val route = LocalCurrentRoute.current
    val tab = LocalCurrentTab.current
    val pending = SearchLanding.pendingTarget
    val resources = LocalResources.current
    val matchedTarget = pending?.takeIf {
        isActiveTab && route != null && it.route == route && (it.tab < 0 || it.tab == tab)
    }

    LaunchedEffect(matchedTarget?.requestId) {
        val target = matchedTarget ?: return@LaunchedEffect
        val targetTitle = runCatching { resources.getString(target.titleRes) }.getOrNull().orEmpty()
        val targetSection = if (target.sectionRes != 0) {
            runCatching { resources.getString(target.sectionRes) }.getOrNull()
        } else {
            null
        }
        if (targetTitle.isEmpty()) {
            SearchLanding.consumeTarget(target.requestId)
            return@LaunchedEffect
        }

        // Wait until first layout finishes and the target row attaches (or time out for collapsed rows).
        var rowCoords: LayoutCoordinates? = null
        val deadline = System.nanoTime() + ROW_WAIT_TIMEOUT_NS
        while (true) {
            val viewportReady = controller.viewportCoords?.isAttached == true &&
                scrollState.maxValue != Int.MAX_VALUE
            rowCoords = controller.findRow(targetTitle, targetSection)
            if (viewportReady && rowCoords != null) break
            if (System.nanoTime() >= deadline) break
            withFrameNanos { }
        }
        val sectionCoords = if (rowCoords == null && !targetSection.isNullOrEmpty()) {
            controller.findSection(targetSection)
        } else {
            null
        }
        val targetCoords = rowCoords ?: sectionCoords
        if (targetCoords == null || !targetCoords.isAttached) {
            SearchLanding.consumeTarget(target.requestId)
            return@LaunchedEffect
        }

        val viewport = controller.viewportCoords
        if (viewport != null && viewport.isAttached && scrollState.maxValue != Int.MAX_VALUE) {
            val visualY = viewport.localPositionOf(targetCoords, Offset.Zero).y
            val rowHeight = targetCoords.size.height.toFloat()
            val contentY = scrollState.value + visualY
            val collapsedTop = (topPaddingPx() + scrollBehavior.state.heightOffsetLimit).coerceAtLeast(0f)
            val visibleHeight = (viewport.size.height.toFloat() - collapsedTop - bottomPaddingPx()).coerceAtLeast(rowHeight)
            val desiredVisualY = collapsedTop + ((visibleHeight - rowHeight) * 0.35f).coerceAtLeast(24f)
            val desiredScroll = (contentY - desiredVisualY).roundToInt().coerceIn(0, scrollState.maxValue)
            coroutineScope {
                launch {
                    val state = scrollBehavior.state
                    state.contentOffset = -desiredScroll.toFloat()
                    if (state.heightOffsetLimit < 0f) {
                        val goal = if (desiredScroll > 0) state.heightOffsetLimit else 0f
                        if (state.heightOffset != goal) {
                            animate(
                                initialValue = state.heightOffset,
                                targetValue = goal,
                                animationSpec = scrollBehavior.snapAnimationSpec ?: spring(),
                            ) { v, _ -> state.heightOffset = v }
                        }
                    }
                }
                if (desiredScroll != scrollState.value) {
                    scrollState.animateScrollTo(desiredScroll)
                }
            }
        }

        delay(POST_SCROLL_BEAT_MS)
        controller.activeHighlight = if (rowCoords != null) {
            HighlightSelection(target.requestId, title = targetTitle, section = targetSection)
        } else {
            HighlightSelection(target.requestId, title = null, section = targetSection)
        }
        SearchLanding.consumeTarget(target.requestId)
        delay(HIGHLIGHT_TOTAL_MS)
        if (controller.activeHighlight?.requestId == target.requestId) {
            controller.activeHighlight = null
        }
    }
}

/**
 * Companion effect for [LazyListState]-backed pages (such as AppShortcutsPage and AboutPage):
 * highlights a matched row once composed, scrolling to the top if it has not appeared yet.
 */
@Composable
internal fun SearchLazyHighlightEffect(
    controller: SearchHighlightController,
    listState: LazyListState,
) {
    val route = LocalCurrentRoute.current
    val tab = LocalCurrentTab.current
    val pending = SearchLanding.pendingTarget
    val resources = LocalResources.current
    val matchedTarget = pending?.takeIf {
        route != null && it.route == route && (it.tab < 0 || it.tab == tab)
    }

    LaunchedEffect(matchedTarget?.requestId) {
        val target = matchedTarget ?: return@LaunchedEffect
        val targetTitle = runCatching { resources.getString(target.titleRes) }.getOrNull().orEmpty()
        val targetSection = if (target.sectionRes != 0) {
            runCatching { resources.getString(target.sectionRes) }.getOrNull()
        } else {
            null
        }
        if (targetTitle.isEmpty()) {
            SearchLanding.consumeTarget(target.requestId)
            return@LaunchedEffect
        }
        var rowCoords: LayoutCoordinates? = null
        val deadline = System.nanoTime() + ROW_WAIT_TIMEOUT_NS
        while (rowCoords == null && System.nanoTime() < deadline) {
            rowCoords = controller.findRow(targetTitle, targetSection)
            if (rowCoords != null) break
            withFrameNanos { }
        }
        if (rowCoords == null && listState.firstVisibleItemIndex > 0) {
            listState.animateScrollToItem(0)
            withFrameNanos { }
            rowCoords = controller.findRow(targetTitle, targetSection)
        }
        delay(POST_SCROLL_BEAT_MS)
        if (rowCoords != null) {
            controller.activeHighlight = HighlightSelection(target.requestId, title = targetTitle, section = targetSection)
            SearchLanding.consumeTarget(target.requestId)
            delay(HIGHLIGHT_TOTAL_MS)
            if (controller.activeHighlight?.requestId == target.requestId) {
                controller.activeHighlight = null
            }
        } else {
            SearchLanding.consumeTarget(target.requestId)
        }
    }
}

/** Registers a preference row with the enclosing [SearchHighlightController] and draws its pulse. */
@Composable
internal fun Modifier.searchHighlight(title: String): Modifier {
    val controller = LocalSearchHighlightController.current ?: return this
    val section = LocalCurrentSectionTitle.current
    val anchorKey = remember(title, section) { RowAnchorKey(title, section) }
    DisposableEffect(controller, anchorKey) {
        onDispose { controller.unregisterRow(anchorKey) }
    }
    val matchedRequestId = controller.matchesRow(title, section)
    return this
        .onGloballyPositioned { coords -> controller.registerRow(anchorKey, coords) }
        .highlightPulse(matchedRequestId)
}

/** Registers a section card as a fallback anchor when a target row inside it is collapsed. */
@Composable
internal fun Modifier.searchSectionAnchor(title: String): Modifier {
    val controller = LocalSearchHighlightController.current ?: return this
    DisposableEffect(controller, title) {
        onDispose { controller.unregisterSection(title) }
    }
    val matchedRequestId = controller.matchesSection(title)
    return this
        .onGloballyPositioned { coords -> controller.registerSection(title, coords) }
        .highlightPulse(matchedRequestId)
}

@Composable
private fun Modifier.highlightPulse(requestId: Long?): Modifier {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(requestId) {
        if (requestId != null) {
            alpha.snapTo(0f)
            alpha.animateTo(0.22f, tween(durationMillis = 220))
            alpha.animateTo(0.08f, tween(durationMillis = 260))
            alpha.animateTo(0.22f, tween(durationMillis = 260))
            delay(440)
            alpha.animateTo(0f, tween(durationMillis = 620))
        } else {
            alpha.snapTo(0f)
        }
    }
    val color = MiuixTheme.colorScheme.primary
    return drawWithContent {
        drawContent()
        val current = alpha.value
        if (current > 0.001f) {
            drawRect(color = color.copy(alpha = current))
        }
    }
}
