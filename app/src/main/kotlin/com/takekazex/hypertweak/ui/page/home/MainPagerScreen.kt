package com.takekazex.hypertweak.ui.page.home

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.takekazex.hypertweak.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.takekazex.hypertweak.ui.chrome.LocalTopBarSearchExpanded
import com.takekazex.hypertweak.ui.liquid.IosLiquidGlassActionButton
import com.takekazex.hypertweak.ui.page.search.SettingsSearchOverlay
import com.takekazex.hypertweak.ui.search.LocalCurrentTab
import com.takekazex.hypertweak.ui.search.LocalIsActiveTab
import com.takekazex.hypertweak.ui.search.SearchEntry
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import com.takekazex.hypertweak.settings.contract.HotReloadReport
import com.takekazex.hypertweak.ui.app.LocalAppSettings
import com.takekazex.hypertweak.ui.chrome.AppUiStyle
import com.takekazex.hypertweak.ui.chrome.BottomBarStyle
import com.takekazex.hypertweak.ui.chrome.LocalAppUiStyle
import com.takekazex.hypertweak.ui.chrome.bottomBarStyle
import com.takekazex.hypertweak.ui.chrome.isAppInDarkTheme
import com.takekazex.hypertweak.ui.effect.AppBlurMode
import com.takekazex.hypertweak.ui.effect.LocalAppBlurMode
import com.takekazex.hypertweak.ui.effect.appTextureBlur
import com.takekazex.hypertweak.ui.effect.rememberContentReady
import com.takekazex.hypertweak.ui.liquid.IosLiquidGlassNavigationBar
import com.takekazex.hypertweak.ui.liquid.MainPagerState
import com.takekazex.hypertweak.ui.page.app.SettingsScreenContent
import com.takekazex.hypertweak.util.restart.RestartScopeSelection
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.FloatingToolbarDefaults
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.NavigationRailValue
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.rememberNavigationRailState
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.glass.Search
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.glass.HomeOutline
import top.yukonga.miuix.kmp.icon.glass.SettingsOutline
import top.yukonga.miuix.kmp.icon.glass.Tune
import top.yukonga.miuix.kmp.material.EdgeStrokes
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.pagerGestureOverride

@Composable
internal fun MainPagerScreen(
    mainPagerState: MainPagerState,
    backdrop: LayerBackdrop,
    moduleActive: Boolean,
    hotReloadAvailable: Boolean,
    hotReloading: Boolean,
    hotReloadTargets: List<String>,
    hotReloadReport: HotReloadReport?,
    pendingRestartScopes: RestartScopeSelection,
    searchExpanded: Boolean,
    onSearch: () -> Unit,
    onSearchDismiss: () -> Unit,
    onSearchOpen: (SearchEntry) -> Unit,
    onNavigateToSystemLauncher: () -> Unit,
    onNavigateToSystemUi: () -> Unit,
    onNavigateToPhrase: () -> Unit,
    onNavigateToSms: () -> Unit,
    onNavigateToScreenRecorder: () -> Unit,
    onNavigateToScreenshot: () -> Unit,
    onNavigateToFlip: () -> Unit,
    onNavigateToDownloadManager: () -> Unit,
    onNavigateToSecurityCenter: () -> Unit,
    hideLauncherIcon: Boolean,
    onHideLauncherIconChange: (Boolean) -> Unit,
    onNavigateToPurification: () -> Unit,
    onNavigateToSystemSettings: () -> Unit,
    onNavigateToPersonalAssistant: () -> Unit,
    onNavigateToBluetooth: () -> Unit,
    onNavigateToPowerKeeper: () -> Unit,
    onNavigateToAbout: () -> Unit,
    onNavigateToAppearance: () -> Unit,
    onNavigateToScopePrompts: () -> Unit,
    onNavigateToBackupRestore: () -> Unit,
    onNavigateToHiddenFeatures: () -> Unit,
    onNavigateToAppShortcuts: () -> Unit,
    onNavigateToAospRestore: () -> Unit,
    onNavigateToSystemFramework: () -> Unit,
    onNavigateToGoogleServices: () -> Unit,
    onNavigateToIconTuner: () -> Unit,
    onNavigateToGlassTuner: () -> Unit,
    onNavigateToCameraWatermark: () -> Unit,
    onNavigateToExperimentalFeatures: () -> Unit,
    onNavigateToControlCenterCorner: () -> Unit,
    onNavigateToControlCenterResize: () -> Unit,
    onNavigateToDeviceInfo: () -> Unit,
    onNavigateToBatteryInfo: () -> Unit,
    onHotReload: () -> Unit,
    onRestartAllScopes: () -> Unit,
    onRestartScope: (RestartScopeSelection) -> Unit,
    snackbarHostState: SnackbarHostState,
) {
    val appSettings = LocalAppSettings.current
    val pagerState = mainPagerState.pagerState
    val showNavigationRail = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val uiStyle = LocalAppUiStyle.current
    val navigationItems = mainNavigationItems()
    val contentReady = rememberContentReady()
    val barStyle = bottomBarStyle(uiStyle, appSettings.useFloatingBottomBar, appSettings.floatingBarStyle)
    // Every bottom bar carries search beside its tabs, and the OS4 glass rail as a secondary item;
    // only the OS3 classic rail has no slot and falls back to a top-bar button. Settings never
    // offers search.
    val topBarSearch = if (showNavigationRail && uiStyle == AppUiStyle.Os3) onSearch else null
    val glassSearch = uiStyle == AppUiStyle.Os4
    val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded && glassSearch)

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        // Upstream search host: only the page fades here; the top bars scale and blur through
        // LocalTopBarSearchExpanded, and the overlay owns semantics while open.
        modifier = Modifier
            .graphicsLayer { alpha = searchBarAlpha.value }
            .then(if (searchExpanded && glassSearch) Modifier.clearAndSetSemantics { } else Modifier),
        // Hosts the one-shot "updated successfully" snackbar. It lives on the root Scaffold because
        // the app always starts here, so a notice queued before the first frame still has a host.
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (!showNavigationRail) {
                MainBottomBar(barStyle, navigationItems, mainPagerState, backdrop, onSearch)
            }
        },
    ) { padding ->
        val pagerFling = PagerDefaults.flingBehavior(state = pagerState, snapAnimationSpec = PagerNavigationSpringSpec)
        MainPagerLayout(showNavigationRail, navigationItems, mainPagerState, backdrop) {
            CompositionLocalProvider(LocalTopBarSearchExpanded provides (searchExpanded && glassSearch).takeIf { glassSearch }) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize().pagerGestureOverride(
                    pagerState = pagerState,
                    flingBehavior = pagerFling,
                ),
                flingBehavior = pagerFling,
                userScrollEnabled = false,
                pageNestedScrollConnection = PagerGestureNestedScrollConnection,
                // Keep the adjacent tab pre-composed for a smooth swipe without keeping all
                // three tabs alive.
                beyondViewportPageCount = 1
            ) { page ->
                val isCurrent = page == pagerState.currentPage
                CompositionLocalProvider(
                    LocalCurrentTab provides page,
                    LocalIsActiveTab provides (pagerState.settledPage == page),
                ) {
                when (page) {
                    0 -> {
                        if (isCurrent || contentReady) {
                            HomeScreenContent(
                                padding = padding,
                                onNavigateToSearch = topBarSearch,
                                moduleActive = moduleActive,
                                hotReloadAvailable = hotReloadAvailable,
                                hotReloading = hotReloading,
                                hotReloadTargets = hotReloadTargets,
                                hotReloadReport = hotReloadReport,
                                pendingRestartScopes = pendingRestartScopes,
                                onNavigateToHiddenFeatures = onNavigateToHiddenFeatures,
                                onNavigateToDeviceInfo = onNavigateToDeviceInfo,
                                onNavigateToBatteryInfo = onNavigateToBatteryInfo,
                                onHotReload = onHotReload,
                                onRestartAllScopes = onRestartAllScopes,
                                onRestartScope = onRestartScope
                            )
                        }
                    }
                    1 -> {
                        if (isCurrent || contentReady) {
                            TweaksScreenContent(
                                padding = padding,
                                onNavigateToSearch = topBarSearch,
                                onNavigateToSystemLauncher = onNavigateToSystemLauncher,
                                onNavigateToSystemUi = onNavigateToSystemUi,
                                onNavigateToPurification = onNavigateToPurification,
                                onNavigateToSystemSettings = onNavigateToSystemSettings,
                                onNavigateToPersonalAssistant = onNavigateToPersonalAssistant,
                                onNavigateToBluetooth = onNavigateToBluetooth,
                                onNavigateToPowerKeeper = onNavigateToPowerKeeper,
                                onNavigateToPhrase = onNavigateToPhrase,
                                onNavigateToSms = onNavigateToSms,
                                onNavigateToScreenRecorder = onNavigateToScreenRecorder,
                                onNavigateToScreenshot = onNavigateToScreenshot,
                                onNavigateToFlip = onNavigateToFlip,
                                onNavigateToDownloadManager = onNavigateToDownloadManager,
                                onNavigateToSecurityCenter = onNavigateToSecurityCenter,
                                onNavigateToAospRestore = onNavigateToAospRestore,
                                onNavigateToSystemFramework = onNavigateToSystemFramework,
                                onNavigateToGoogleServices = onNavigateToGoogleServices,
                                onNavigateToCameraWatermark = onNavigateToCameraWatermark,
                            )
                        }
                    }
                    2 -> {
                        if (isCurrent || contentReady) {
                            SettingsScreenContent(
                                padding = padding,
                                hideLauncherIcon = hideLauncherIcon,
                                onHideLauncherIconChange = onHideLauncherIconChange,
                                onNavigateToExperimentalFeatures = onNavigateToExperimentalFeatures,
                                themeSummary = listOf(
                                    stringResource(R.string.main_theme_follow_system),
                                    stringResource(R.string.main_theme_light),
                                    stringResource(R.string.main_theme_dark)
                                ).getOrElse(appSettings.themeMode) { stringResource(R.string.main_theme_follow_system) },
                                onNavigateToAppearance = onNavigateToAppearance,
                                onNavigateToScopePrompts = onNavigateToScopePrompts,
                                onNavigateToBackupRestore = onNavigateToBackupRestore,
                                onNavigateToAbout = onNavigateToAbout,
                                onNavigateToAppShortcuts = onNavigateToAppShortcuts,
                            )
                        }
                    }
                }
                }
            }
            }
        }
    }
    if (glassSearch) {
        SettingsSearchOverlay(
            expanded = searchExpanded,
            onDismissRequest = onSearchDismiss,
            onOpen = onSearchOpen,
        )
    }
    }
}

/** The three main tabs, shared by the bottom bars, the rails and the OS4 glass rail host. */
@Composable
internal fun mainNavigationItems(): List<NavigationItem> = listOf(
    NavigationItem(stringResource(R.string.main_tab_home), MiuixIcons.Glass.HomeOutline),
    NavigationItem(stringResource(R.string.main_tab_tweaks), MiuixIcons.Glass.Tune),
    NavigationItem(stringResource(R.string.main_tab_settings), MiuixIcons.Glass.SettingsOutline),
)


/** The Settings tab never offers search. */
internal const val SETTINGS_PAGE = 2

/**
 * The main bottom bar in the style picked in Appearance (see [BottomBarStyle]). Every style offers
 * search except on the Settings tab: the glass bar as upstream's independent trailing action
 * (which animates away), the liquid bar as a matching liquid circle beside its capsule, and the
 * classic Miuix bars as a fourth, never-selected item.
 */
@Composable
private fun MainBottomBar(
    style: BottomBarStyle,
    navigationItems: List<NavigationItem>,
    mainPagerState: MainPagerState,
    backdrop: LayerBackdrop,
    onSearch: () -> Unit,
) {
    val blurActive = LocalAppBlurMode.current != AppBlurMode.Off
    val selected = mainPagerState.selectedPage
    val searchLabel = stringResource(R.string.search_title)
    val showSearch = selected != SETTINGS_PAGE
    when (style) {
        BottomBarStyle.Glass -> {
            val glassItems = remember(navigationItems) {
                navigationItems.map { GlassNavigationItem(icon = it.icon, label = it.label) }
            }
            // Official Miuix GlassPage layout: 24dp horizontal inset, full available width on
            // phones, and capped at 344dp + trailing action width on wide screens.
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                GlassNavigationBar(
                    items = glassItems,
                    selectedIndex = selected,
                    onSelect = mainPagerState::animateToPage,
                    backdrop = if (blurActive) backdrop else null,
                    modifier = Modifier.layout { measurable, constraints ->
                        val actionWidth = (GlassNavigationBarDefaults.Height + GlassNavigationBarDefaults.ActionSpacing).roundToPx()
                        val available = constraints.maxWidth - actionWidth + (10.dp * (glassItems.size - 1) - 6.dp).roundToPx()
                        val width = if (constraints.hasBoundedWidth && available > 400.dp.roundToPx()) {
                            constraints.constrainWidth(344.dp.roundToPx() + actionWidth)
                        } else {
                            constraints.maxWidth
                        }
                        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
                    },
                    trailingAction = if (!showSearch) null else {
                        {
                            GlassIconButton(
                                onClick = onSearch,
                                backdrop = if (blurActive) backdrop else null,
                                size = GlassNavigationBarDefaults.Height,
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Glass.Search,
                                    contentDescription = searchLabel,
                                    modifier = Modifier.size(28.dp),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    },
                )
            }
        }
        BottomBarStyle.IosLiquid -> IosLiquidGlassNavigationBar(
            items = navigationItems,
            selectedIndex = selected,
            onItemClick = mainPagerState::animateToPage,
            isBlurActive = blurActive,
            backdrop = backdrop,
            showTrailingAction = showSearch,
            trailingAction = {
                IosLiquidGlassActionButton(
                    onClick = onSearch,
                    backdrop = backdrop,
                    isBlurActive = blurActive,
                    contentDescription = searchLabel,
                    icon = MiuixIcons.Glass.Search,
                )
            },
        )
        BottomBarStyle.MiuixFloating -> {
            val stroke = if (isAppInDarkTheme()) EdgeStrokes.MiddleDark else EdgeStrokes.MiddleLight
            FloatingNavigationBar(
                modifier = Modifier.appTextureBlur(
                    backdrop = backdrop,
                    shape = RoundedCornerShape(FloatingToolbarDefaults.CornerRadius),
                    blurRadius = 25f,
                    colors = BlurDefaults.blurColors(
                        blendColors = listOf(BlendColorEntry(MiuixTheme.colorScheme.surfaceContainer.copy(0.6f))),
                    ),
                    edgeStroke = stroke,
                ),
                color = Color.Transparent,
            ) {
                navigationItems.forEachIndexed { index, item ->
                    FloatingNavigationBarItem(
                        selected = selected == index,
                        onClick = { mainPagerState.animateToPage(index) },
                        icon = item.icon,
                        label = item.label,
                    )
                }
                if (showSearch) {
                    FloatingNavigationBarItem(
                        selected = false,
                        onClick = onSearch,
                        icon = MiuixIcons.Glass.Search,
                        label = searchLabel,
                    )
                }
            }
        }
        BottomBarStyle.Miuix -> NavigationBar(
            modifier = Modifier.fillMaxWidth().appTextureBlur(
                backdrop = backdrop,
                shape = RectangleShape,
                blurRadius = 25f,
                colors = BlurDefaults.blurColors(
                    blendColors = listOf(BlendColorEntry(MiuixTheme.colorScheme.surface.copy(0.8f))),
                ),
            ),
            color = Color.Transparent,
        ) {
            navigationItems.forEachIndexed { index, item ->
                NavigationBarItem(
                    selected = selected == index,
                    onClick = { mainPagerState.animateToPage(index) },
                    icon = item.icon,
                    label = item.label,
                )
            }
            if (showSearch) {
                NavigationBarItem(
                    selected = false,
                    onClick = onSearch,
                    icon = MiuixIcons.Glass.Search,
                    label = searchLabel,
                )
            }
        }
    }
}

@Composable
private fun MainPagerLayout(
    showNavigationRail: Boolean,
    navigationItems: List<NavigationItem>,
    mainPagerState: MainPagerState,
    backdrop: LayerBackdrop,
    content: @Composable () -> Unit,
) {
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val expandRail = width >= 1200.dp
    val railState = rememberNavigationRailState(
        initialValue = if (expandRail) NavigationRailValue.Expanded else NavigationRailValue.Collapsed,
    )
    LaunchedEffect(expandRail) {
        if (expandRail) railState.expand() else railState.collapse()
    }
    if (showNavigationRail && LocalAppUiStyle.current == AppUiStyle.Os4) {
        // The OS4 glass rail is owned by the nav container, outside NavDisplay, so it stays on
        // secondary pages too; the pager only fills the screen (see HyperTweakNavContainer).
        Box(Modifier.fillMaxSize()) { content() }
        return
    }
    Row(Modifier.fillMaxSize()) {
        if (showNavigationRail) {
            NavigationRail(
                state = railState,
                expandContentDescription = stringResource(R.string.main_navigation_rail_expand),
                collapseContentDescription = stringResource(R.string.main_navigation_rail_collapse),
            ) {
                navigationItems.forEachIndexed { index, item ->
                    NavigationRailItem(
                        selected = mainPagerState.selectedPage == index,
                        onClick = { mainPagerState.animateToPage(index) },
                        icon = item.icon,
                        label = item.label,
                    )
                }
            }
        }
        val paneInsets = if (showNavigationRail) {
            // The rail already occupies the start cutout and side navigation-bar insets.
            Modifier.consumeWindowInsets(
                WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Start),
            ).clipToBounds()
        } else {
            Modifier
        }
        Box(
            Modifier.weight(1f).fillMaxHeight().then(paneInsets).then(
                if (LocalAppBlurMode.current != AppBlurMode.Off) Modifier.layerBackdrop(backdrop) else Modifier,
            ),
        ) {
            content()
        }
    }
}
