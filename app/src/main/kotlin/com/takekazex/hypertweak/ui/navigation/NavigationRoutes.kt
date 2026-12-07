package com.takekazex.hypertweak.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.takekazex.hypertweak.ui.page.Route
import com.takekazex.hypertweak.ui.page.routeFromSaveKey
import com.takekazex.hypertweak.ui.search.LocalCurrentRoute
import top.yukonga.miuix.kmp.nav.core.NavController
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder

/** Singleton routes must occur only once: Miuix uses the route as its content key. */
internal fun NavController.navigateTo(route: Route) {
    if (route in backStack) {
        popUntil { it == route }
    } else {
        push(route)
    }
}

/** Registers a route entry and provides [LocalCurrentRoute] so search jump/highlight targets match it. */
internal inline fun <reified T : Route> NavEntryBuilder.routeEntry(
    crossinline content: @Composable (T) -> Unit,
) {
    entry<T> { route ->
        CompositionLocalProvider(LocalCurrentRoute provides route) {
            content(route)
        }
    }
}

/** Also repair stacks saved before duplicate route admission was prevented. */
internal fun restoreNavigationRoutes(keys: List<String>): List<Route> =
    keys.mapNotNull(::routeFromSaveKey).distinct().ifEmpty { listOf(Route.Main) }
