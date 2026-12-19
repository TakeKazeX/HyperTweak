package com.takekazex.hypertweak.hook.rules.market

import org.junit.Assert.*
import org.junit.Test

class MarketTabFilterTest {
    @Test fun promotionsAreRemovedOnlyFromHomeAndNeverEmptyIt() {
        val home = "native_market_home"
        val vip = "incentive_membership"
        val tabs = mapOf(home to mutableListOf("rank", "must-have", vip, "award", "xiaomishipin", "software_sub5"),
            "game" to mutableListOf(vip, "other"))
        fun filter() = MarketTabFilter.removeHomePromotions(tabs.keys.toList(), { tabs[it] }, { it as String })
        filter()
        assertEquals(listOf("rank", "award", "software_sub5"), tabs[home])
        assertEquals(listOf(vip, "other"), tabs["game"])
        tabs.getValue(home).apply { clear(); add(vip) }
        filter()
        assertEquals(listOf(vip), tabs[home])
    }

    @Test fun homeFeedKeepsTheSourceForRestoreAndPreservesUnknownCards() {
        val page = listOf("horizontalApps", "verticalApps", "horizontalApps", "verticalHotWords", "other", "verticalApps")
        assertEquals(listOf("verticalApps", "other", "verticalApps"), MarketHome.filter(page) { it as String })
        assertEquals(6, page.size)
    }

    @Test fun bannerIsLimitedToTheLocalSoftwareTab() {
        val url = "file:///data/user/0/com.xiaomi.market/files/web-res-3254/software.html?loadingViewTimeout=10000000&ref_config=software_sub5&refs=subtab"
        assertTrue(MarketHome.softwarePage(url))
        assertFalse(MarketHome.softwarePage(url.replace("software_sub5", "software_sub50")))
        assertFalse(MarketHome.softwarePage(url.replace("file:///", "https://example.org/")))
        assertFalse(MarketHome.softwarePage(url.replace("software.html", "index.html")))
    }

}
