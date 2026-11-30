package com.takekazex.hypertweak.settings.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareMenuListsTest {
    @Test fun decodeDropsMalformedAndDuplicateEntriesInOrder() {
        val raw = "b.app/.Send\n\n  a.app/a.app.Share \nnot-a-component\nb.app/.Send\n/x\nx/\na/b/c\nwith space/x"
        assertEquals(listOf("b.app/.Send", "a.app/a.app.Share"), ShareMenuLists.decode(raw))
        assertEquals("b.app/.Send\na.app/a.app.Share", ShareMenuLists.encode(listOf("b.app/.Send", "bad", "a.app/a.app.Share", "b.app/.Send")))
    }

    @Test fun pinnedEntriesLeadInPinOrderAndTheRestKeepNativeOrder() {
        val items = listOf("w/1", "x/1", "y/1", "z/1")
        assertEquals(listOf("z/1", "x/1", "w/1", "y/1"), ShareMenuLists.pinnedOrder(items, listOf("z/1", "gone/1", "x/1")) { listOf(it) })
    }

    @Test fun mergedTileRanksByItsEarliestPinnedComponent() {
        val tiles = listOf(listOf("a/1"), listOf("wx/send", "wx/moments"), listOf("b/1"))
        val ordered = ShareMenuLists.pinnedOrder(tiles, listOf("b/1", "wx/moments")) { it }
        assertEquals(listOf(listOf("b/1"), listOf("wx/send", "wx/moments"), listOf("a/1")), ordered)
    }

    @Test fun unchangedOrderReportsNull() {
        assertNull(ShareMenuLists.pinnedOrder(listOf("a/1", "b/1"), listOf("a/1")) { listOf(it) })
        assertNull(ShareMenuLists.pinnedOrder(listOf("a/1", "b/1"), emptyList()) { listOf(it) })
        assertNull(ShareMenuLists.pinnedOrder(listOf("a/1", "b/1"), listOf("c/1")) { listOf(it) })
    }
}
