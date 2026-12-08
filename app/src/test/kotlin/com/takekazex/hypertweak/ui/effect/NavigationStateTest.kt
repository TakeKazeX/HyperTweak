package com.takekazex.hypertweak.ui.effect

import androidx.compose.runtime.toMutableStateList
import com.takekazex.hypertweak.ui.page.Route
import com.takekazex.hypertweak.ui.navigation.navigateTo
import com.takekazex.hypertweak.ui.navigation.restoreNavigationRoutes
import com.takekazex.hypertweak.ui.page.saveKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import top.yukonga.miuix.kmp.nav.core.NavController
import top.yukonga.miuix.kmp.nav.core.NavKey

class NavigationStateTest {
    @Test fun navigatingToAnExistingRouteReturnsToItWithoutDuplicatingKeys() {
        val stack = listOf<NavKey>(Route.Main, Route.BatteryInfo, Route.DeviceInfo)
            .toMutableStateList()
        val controller = NavController(stack)
        controller.navigateTo(Route.BatteryInfo)
        assertEquals(listOf(Route.Main, Route.BatteryInfo), stack.toList())
        controller.navigateTo(Route.Main)
        assertEquals(listOf(Route.Main), stack.toList())
        assertFalse(controller.pop())
    }

    @Test fun reorganizedSubmenuRoutesRoundTripThroughSaveKeys() {
        val routes = listOf(
            Route.SystemSettings,
            Route.PersonalAssistant,
            Route.Bluetooth,
            Route.PowerKeeper,
            Route.SystemUiLockscreen,
            Route.SystemUiControlCenter,
            Route.SystemUiVolumePanel,
            Route.SystemUiNavigationBar,
            Route.LauncherRecents,
            Route.LauncherBackGesture,
            Route.SecurityAppDetails,
            Route.SecuritySidebar,
            Route.SecurityBattery,
            Route.SecurityChecks,
            Route.SecurityPrivacy,
        )
        assertEquals(routes, restoreNavigationRoutes(routes.map { it.saveKey }))
    }

}
