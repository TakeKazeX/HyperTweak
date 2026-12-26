package com.takekazex.hypertweak.ui.chrome

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.R
import com.takekazex.hypertweak.ui.effect.rememberContentReady
import com.takekazex.hypertweak.ui.search.LocalCurrentTab
import com.takekazex.hypertweak.ui.search.LocalSearchHighlightController
import com.takekazex.hypertweak.ui.search.SearchHighlightController
import com.takekazex.hypertweak.ui.search.SearchLazyHighlightEffect
import com.takekazex.hypertweak.ui.search.SearchScrollEffect
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.MiuixPopupHost
import top.yukonga.miuix.kmp.utils.overScrollVertical

/** Gap between the top bar and the first item, and below the last item. */
private val ContentTopGap: Dp = 8.dp
private val ContentBottomGap: Dp = 16.dp

/**
 * The frame every page uses: top bar, scroll behavior, top-bar backdrop, popup host and insets.
 *
 * [content] receives the Scaffold padding (top bar, system bars and cutout on every side). Lay
 * content out *under* the bar using it, never below it, so the bar can collapse and blur over the
 * scrolled content. Most pages use [AppScrollPage] or [AppLazyPage] instead.
 *
 * [backdrop] records only the page content, for the top bar (upstream two-level sampling); the
 * floating overlays sample the whole-page [PageBackdropBox] recording instead. The recording is
 * applied before the rail inset so the bar's blur never gets cut at the rail edge.
 *
 * The backdrop is captured from the first frame in OS4 (glass must never enter as its fallback);
 * OS3 keeps deferring it until the entry transition settles.
 */
@Composable
fun AppPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    backContentDescription: String = stringResource(R.string.debug_back),
    subtitle: String = "",
    expandable: Boolean = true,
    scrollBehavior: ScrollBehavior = MiuixScrollBehavior(),
    backdrop: LayerBackdrop? = rememberPageBackdrop(),
    contentScrolled: Boolean? = null,
    titleAlpha: (() -> Float)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    topBarBottom: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val ready = rememberContentReady() || LocalAppUiStyle.current == AppUiStyle.Os4
    val barBackdrop = backdrop?.takeIf { ready }
    CompositionLocalProvider(
        LocalAppOverlayHost provides true,
        LocalTopAppBarBackdrop provides barBackdrop,
    ) {
        Scaffold(
            modifier = modifier,
            topBar = {
                AppTopBar(
                    title = title,
                    scrollBehavior = scrollBehavior,
                    onBack = onBack,
                    backContentDescription = backContentDescription,
                    subtitle = subtitle,
                    expandable = expandable,
                    contentScrolled = contentScrolled,
                    titleAlpha = titleAlpha,
                    actions = actions,
                    bottomContent = topBarBottom,
                )
            },
            snackbarHost = snackbarHost,
            popupHost = { MiuixPopupHost() },
        ) { padding ->
            Box(Modifier.fillMaxSize().then(if (barBackdrop != null) Modifier.layerBackdrop(barBackdrop) else Modifier)) {
                Box(Modifier.fillMaxSize().sidebarStartInset()) {
                    content(padding)
                }
            }
        }
    }
}

/**
 * A scrolling column page: [AppPage] + gaps, safe horizontal insets and [appPageScroll].
 *
 * @param bottomInset Space taken by chrome outside the page (the main pager's bottom bar); the
 *   last item clears whichever of it and the system bars is taller.
 */
@Composable
fun AppScrollPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    backContentDescription: String = stringResource(R.string.debug_back),
    subtitle: String = "",
    scrollState: ScrollState = rememberScrollState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    bottomInset: Dp = 0.dp,
    actions: @Composable RowScope.() -> Unit = {},
    topBarBottom: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val highlightController = remember { SearchHighlightController() }
    AppPage(
        title = title,
        onBack = onBack,
        modifier = modifier,
        backContentDescription = backContentDescription,
        subtitle = subtitle,
        scrollBehavior = scrollBehavior,
        actions = actions,
        topBarBottom = topBarBottom,
        snackbarHost = snackbarHost,
    ) { padding ->
        val direction = LocalLayoutDirection.current
        val density = LocalDensity.current
        val topPaddingPx = with(density) { (padding.calculateTopPadding() + ContentTopGap).toPx() }
        val bottomPaddingPx = with(density) { (maxOf(padding.calculateBottomPadding(), bottomInset) + ContentBottomGap).toPx() }
        SearchScrollEffect(
            controller = highlightController,
            scrollState = scrollState,
            scrollBehavior = scrollBehavior,
            topPaddingPx = { topPaddingPx },
            bottomPaddingPx = { bottomPaddingPx },
        )
        CompositionLocalProvider(LocalSearchHighlightController provides highlightController) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = padding.calculateStartPadding(direction), end = padding.calculateEndPadding(direction))
                    .onGloballyPositioned { highlightController.viewportCoords = it }
                    .appPageScroll(scrollBehavior)
                    .verticalScroll(scrollState, overscrollEffect = null),
                verticalArrangement = verticalArrangement,
            ) {
                Spacer(Modifier.height(padding.calculateTopPadding() + ContentTopGap))
                content()
                Spacer(Modifier.height(maxOf(padding.calculateBottomPadding(), bottomInset) + ContentBottomGap))
            }
        }
    }
}

/**
 * A tabbed [AppScrollPage]: [AppTabRow] under the title and one horizontally swipeable page per
 * tab, after the upstream example's tabbed IconPage (v0.9.5-rc01): one top bar and one shared
 * [MiuixScrollBehavior], a scroll state per page, and overlap taken from the visible page. All
 * pages stay composed so switching never reloads them. [selectedTab] is the saved tab and follows
 * taps and settled swipes.
 *
 * The glass band's blur follows the shared behavior's collapsedFraction, so when a swipe or tap
 * commits to a page the title is animated to that page's state (collapsed if it is scrolled,
 * expanded at its top), as upstream does before scrolling to a search result.
 *
 * [selectedTab] may also change from outside (a search result landing on a tab of a page already on
 * the back stack); the pager then animates to it.
 *
 * @param topBarContent Pinned in the bar above the tab row (a live preview), never swiped.
 * @param header Shown at the top of every page, for state shared by all tabs (loading, errors).
 */
@Composable
fun AppTabPagerPage(
    title: String,
    onBack: (() -> Unit)?,
    tabs: List<String>,
    selectedTab: Int,
    onSelectedTabChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backContentDescription: String = stringResource(R.string.debug_back),
    actions: @Composable RowScope.() -> Unit = {},
    topBarContent: @Composable () -> Unit = {},
    header: @Composable ColumnScope.() -> Unit = {},
    page: @Composable ColumnScope.(Int) -> Unit,
) {
    if (tabs.isEmpty()) return
    val scrollBehavior = MiuixScrollBehavior()
    val pagerState = rememberPagerState(initialPage = selectedTab.coerceIn(tabs.indices)) { tabs.size }
    val scope = rememberCoroutineScope()
    // Saveable per tab, like rememberScrollState; the instances are stable while the tab count is.
    val scrollStates = List(tabs.size) { rememberScrollState() }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect(onSelectedTabChange)
    }
    LaunchedEffect(pagerState, selectedTab) {
        val requested = selectedTab.coerceIn(tabs.indices)
        if (requested != pagerState.settledPage && requested != pagerState.targetPage) {
            pagerState.springAnimateToPage(requested)
        }
    }
    LaunchedEffect(pagerState, scrollBehavior) {
        snapshotFlow { pagerState.targetPage }.drop(1).collectLatest { target ->
            val state = scrollBehavior.state
            if (state.heightOffsetLimit >= 0f) return@collectLatest
            val goal = if ((scrollStates.getOrNull(target)?.value ?: 0) > 0) state.heightOffsetLimit else 0f
            if (state.heightOffset == goal) return@collectLatest
            animate(state.heightOffset, goal, animationSpec = scrollBehavior.snapAnimationSpec ?: spring()) { value, _ ->
                state.heightOffset = value
            }
        }
    }
    // Upstream `isContentScrolled = activeListState.canScrollBackward`. OS3 keeps its always-blurred
    // bar, where an explicit value would change its look.
    val os4 = LocalAppUiStyle.current == AppUiStyle.Os4
    val pageScrolled by remember(pagerState, tabs.size) {
        derivedStateOf { (scrollStates.getOrNull(pagerState.currentPage)?.value ?: 0) > 0 }
    }
    AppPage(
        title = title,
        onBack = onBack,
        modifier = modifier,
        backContentDescription = backContentDescription,
        scrollBehavior = scrollBehavior,
        contentScrolled = pageScrolled.takeIf { os4 },
        actions = actions,
        topBarBottom = {
            Column(Modifier.fillMaxWidth()) {
                topBarContent()
                // targetPage moves the indicator as soon as a swipe or tap commits to a tab.
                AppTabRow(tabs = tabs, selectedIndex = pagerState.targetPage, onSelect = {
                    scope.launch { pagerState.springAnimateToPage(it) }
                })
            }
        },
    ) { padding ->
        val direction = LocalLayoutDirection.current
        val density = LocalDensity.current
        val topPaddingPx = with(density) { (padding.calculateTopPadding() + ContentTopGap).toPx() }
        val bottomPaddingPx = with(density) { (padding.calculateBottomPadding() + ContentBottomGap).toPx() }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = tabs.lastIndex,
            key = { it },
        ) { index ->
            val tabController = remember(index) { SearchHighlightController() }
            CompositionLocalProvider(
                LocalCurrentTab provides index,
                LocalSearchHighlightController provides tabController,
            ) {
                SearchScrollEffect(
                    controller = tabController,
                    scrollState = scrollStates[index],
                    scrollBehavior = scrollBehavior,
                    topPaddingPx = { topPaddingPx },
                    bottomPaddingPx = { bottomPaddingPx },
                    isActiveTab = pagerState.settledPage == index,
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = padding.calculateStartPadding(direction), end = padding.calculateEndPadding(direction))
                        .onGloballyPositioned { tabController.viewportCoords = it }
                        .appPageScroll(scrollBehavior)
                        .verticalScroll(scrollStates[index], overscrollEffect = null),
                ) {
                    Spacer(Modifier.height(padding.calculateTopPadding() + ContentTopGap))
                    header()
                    page(index)
                    Spacer(Modifier.height(padding.calculateBottomPadding() + ContentBottomGap))
                }
            }
        }
    }
}

/**
 * A lazy list page: [AppPage] with the same gaps and insets as [AppScrollPage].
 *
 * @param dialogs Page-level [AppOverlayDialog]s, composed inside the page but outside the list so
 *   scrolling never disposes them.
 */
@Composable
fun AppLazyPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    backContentDescription: String = stringResource(R.string.debug_back),
    subtitle: String = "",
    state: LazyListState = rememberLazyListState(),
    actions: @Composable RowScope.() -> Unit = {},
    topBarBottom: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    dialogs: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val highlightController = remember { SearchHighlightController() }
    AppPage(
        title = title,
        onBack = onBack,
        modifier = modifier,
        backContentDescription = backContentDescription,
        subtitle = subtitle,
        scrollBehavior = scrollBehavior,
        actions = actions,
        topBarBottom = topBarBottom,
        snackbarHost = snackbarHost,
    ) { padding ->
        SearchLazyHighlightEffect(controller = highlightController, listState = state)
        CompositionLocalProvider(LocalSearchHighlightController provides highlightController) {
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().appPageScroll(scrollBehavior),
                contentPadding = padding.withGaps(),
                overscrollEffect = null,
                content = content,
            )
        }
        dialogs()
    }
}

/** Scaffold padding plus the standard top/bottom gaps, for custom lazy layouts. */
@Composable
fun PaddingValues.withGaps(): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(direction),
        top = calculateTopPadding() + ContentTopGap,
        end = calculateEndPadding(direction),
        bottom = calculateBottomPadding() + ContentBottomGap,
    )
}

/**
 * Page scroll wiring (upstream example `pageScrollModifiers`): elastic overscroll is mirrored into
 * the bar state so the OS4 glass band and buttons follow the visual content position; the nested
 * scroll connection drives title collapse in both styles. This modifier owns the rebound, so the
 * scrollable under it must pass `overscrollEffect = null` (the Miuix theme would add a second one).
 */
@Composable
fun Modifier.appPageScroll(scrollBehavior: ScrollBehavior): Modifier {
    val state = scrollBehavior.state
    val onOffsetChanged: (Float) -> Unit = remember(state) { { state.overscrollOffset = it } }
    return this
        .overScrollVertical(onOffsetChanged = onOffsetChanged)
        .nestedScroll(scrollBehavior.nestedScrollConnection)
}
