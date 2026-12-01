package com.takekazex.hypertweak.settings.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun editingOneTypeExpandsTheLegacyValueAndClearingAllStoresNothing() {
        val stored = CellularTypeNames.withOverride("X", 6, "")
        val overrides = CellularTypeNames.parse(stored)!!
        assertNull(overrides[6])
        assertEquals("X", overrides[10])
        val cleared = CellularTypeNames.types.fold(CellularTypeNames.withOverride("", 6, "4G")) { acc, type ->
            CellularTypeNames.withOverride(acc, type.index, "")
        }
        assertEquals("", cleared)
        assertNull(CellularTypeNames.parse(cleared))
    }

    @Test fun separatorsInsideAnEntryCannotShiftTheTable() {
        val stored = CellularTypeNames.withOverride("", 10, "5,G")
        assertEquals("5G", CellularTypeNames.parse(stored)!![10])
        assertEquals(CellularTypeNames.SIZE, stored.split(',').size)
    }

    @Test fun malformedStorageOrHostTableIsRejected() {
        assertNull(CellularTypeNames.parse("a,b,c"))
        assertNull(CellularTypeNames.apply(host.dropLast(1), List(15) { "X" }))
        assertNull(CellularTypeNames.apply(host.map { null }, List(15) { "X" }))
    }
}
