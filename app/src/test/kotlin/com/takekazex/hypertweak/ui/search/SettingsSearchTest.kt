package com.takekazex.hypertweak.ui.search

import com.takekazex.hypertweak.ui.page.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SettingsSearchTest {
    @Before fun resetLanding() {
        SearchLanding.resetForTest()
    }
    private fun item(route: Route, title: String, summary: String = "", page: String = "", section: String = "", tab: Int = -1) =
        SearchItem(SearchEntry(route, tab, 0, 0, 0, 0), title, summary, page, section)

    private val items = listOf(
        item(Route.SystemUi, "Hide carrier name", summary = "Status bar", page = "System UI", section = "Control center"),
        item(Route.SystemUi, "Clock seconds", page = "System UI", section = "Status bar"),
        item(Route.Screenshot, "Status bar in screenshots", page = "Screenshot"),
        item(Route.Main, "Block spatial audio", page = "Features", section = "Bluetooth", tab = 1),
    )

    private fun titles(query: String) = SettingsSearch.search(items, query).flatMap { g -> g.items.map { it.title } }

    @Test fun blankQueryHasNoResults() {
        assertTrue(SettingsSearch.search(items, "  ").isEmpty())
    }

    @Test fun everyTokenMustMatchSomeText() {
        assertEquals(listOf("Block spatial audio"), titles("bluetooth  SPATIAL"))
        assertTrue(titles("bluetooth carrier").isEmpty())
    }

    @Test fun titleMatchesOutrankPathAndSummaryMatches() {
        // Title prefix, then title, then section, then summary; groups follow their best row.
        assertEquals(
            listOf("Status bar in screenshots", "Clock seconds", "Hide carrier name"),
            titles("status bar"),
        )
        val groups = SettingsSearch.search(items, "status bar")
        assertEquals(listOf("Screenshot", "System UI"), groups.map { it.label })
    }

    @Test fun sameTextForOneDestinationAppearsOnce() {
        val duplicated = items + item(Route.SystemUi, "Clock seconds", page = "System UI")
        assertEquals(1, SettingsSearch.search(duplicated, "clock").single().items.size)
    }

    @Test fun mainPagerTabsAreSeparateGroups() {
        val tabs = listOf(
            item(Route.Main, "Theme", page = "Settings", tab = 2),
            item(Route.Main, "Theme colors", page = "Home", tab = 0),
        )
        assertEquals(2, SettingsSearch.search(tabs, "theme").size)
    }

    @Test fun searchLandingSetsTargetForOptionRowAndClearsForPageEntry() {
        val rowEntry = SearchEntry(Route.SystemUiLockscreen, -1, 10, 20, 30, 40, isPage = false)
        SearchLanding.request(rowEntry)
        val first = SearchLanding.pendingTarget
        assertNotNull(first)
        assertEquals(Route.SystemUiLockscreen, first!!.route)
        assertEquals(30, first.titleRes)
        assertEquals(20, first.sectionRes)

        // Repeating the same row generates a fresh requestId so the highlight re-triggers.
        SearchLanding.request(rowEntry)
        val second = SearchLanding.pendingTarget
        assertNotNull(second)
        assertNotEquals(first.requestId, second!!.requestId)

        // Consuming an older id does not clear the newer request.
        SearchLanding.consumeTarget(first.requestId)
        assertEquals(second.requestId, SearchLanding.pendingTarget?.requestId)

        SearchLanding.consumeTarget(second.requestId)
        assertNull(SearchLanding.pendingTarget)

        // Page-level entries open the page cleanly without scheduling a row highlight.
        val pageEntry = SearchEntry(Route.SuperIsland, -1, 10, 0, 10, 0, isPage = true)
        SearchLanding.request(pageEntry)
        assertNull(SearchLanding.pendingTarget)
    }

    @Test fun searchLandingTracksTabAndRowTogetherForTabbedPages() {
        val tabbedEntry = SearchEntry(Route.IconTuner, 3, 10, 20, 30, 0, isPage = false)
        SearchLanding.request(tabbedEntry)
        assertEquals(3, SearchLanding.pending(Route.IconTuner))
        assertEquals(3, SearchLanding.pendingTarget?.tab)
        assertEquals(30, SearchLanding.pendingTarget?.titleRes)
        assertEquals(3, SearchLanding.consume(Route.IconTuner))
        assertNull(SearchLanding.pending(Route.IconTuner))
    }

    @Test fun highlightControllerMatchesExactRowAndSectionFallback() {
        val controller = SearchHighlightController()
        controller.activeHighlight = HighlightSelection(requestId = 7L, title = "Clock seconds", section = "Status bar")
        assertEquals(7L, controller.matchesRow("Clock seconds", "Status bar"))
        assertNull(controller.matchesRow("Other row", "Status bar"))
        assertNull(controller.matchesSection("Status bar"))

        controller.activeHighlight = HighlightSelection(requestId = 9L, title = null, section = "Status bar")
        assertNull(controller.matchesRow("Clock seconds", "Status bar"))
        assertEquals(9L, controller.matchesSection("Status bar"))
        assertNull(controller.matchesSection("Lockscreen"))
    }
}
