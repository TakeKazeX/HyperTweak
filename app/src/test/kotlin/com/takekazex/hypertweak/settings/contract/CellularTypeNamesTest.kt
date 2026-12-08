package com.takekazex.hypertweak.settings.contract

import org.junit.Assert.assertEquals
import org.junit.Test

class CellularTypeNamesTest {
    private val host = listOf("", "G", "E", "3G", "H", "H+", "4G", "4G+", "", "LTE", "5G", "5G", "5G+", "5GA", "5G")

    @Test fun legacySingleValueStillRewritesEveryType() {
        val names = CellularTypeNames.apply(host, CellularTypeNames.parse(" X ")!!)
        assertEquals(List(15) { "X" }, names)
    }

    @Test fun perTypeOverridesKeepTheHostTextOfUnsetTypes() {
        val stored = CellularTypeNames.withOverride(
            CellularTypeNames.withOverride("", 11, "5G SA"), 13, "5.5G"
        )
        val names = CellularTypeNames.apply(host, CellularTypeNames.parse(stored)!!)!!
        assertEquals("5G SA", names[11])
        assertEquals("5.5G", names[13])
        assertEquals(host.filterIndexed { i, _ -> i != 11 && i != 13 }, names.filterIndexed { i, _ -> i != 11 && i != 13 })
    }

}
