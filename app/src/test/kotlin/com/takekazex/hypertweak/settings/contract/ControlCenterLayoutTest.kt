package com.takekazex.hypertweak.settings.contract

import com.takekazex.hypertweak.settings.contract.ControlCenterLayout.Box
import com.takekazex.hypertweak.settings.contract.ControlCenterLayout.Cell
import com.takekazex.hypertweak.settings.contract.ControlCenterLayout.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlCenterLayoutTest {
    private val L = ControlCenterLayout

    @Test fun stockOrderPacksLikeTheHostGrid() {
        // wifi, cell, media 2x2, brightness 1x2, volume 1x2, device 4x1, two tiles.
        val boxes = listOf(Box(2, 1), Box(2, 1), Box(2, 2), Box(1, 2), Box(1, 2), Box(4, 1), Box(1, 1), Box(1, 1))
        assertEquals(
            listOf(Cell(0, 0), Cell(2, 0), Cell(0, 1), Cell(2, 1), Cell(3, 1), Cell(0, 3), Cell(0, 4), Cell(1, 4)),
            L.pack(boxes),
        )
    }

    @Test fun shortItemsStackBesideATallerOne() {
        // Media 2x2 with two horizontal 2x1 sliders: both sit to its right.
        assertEquals(listOf(Cell(0, 0), Cell(2, 0), Cell(2, 1)), L.pack(listOf(Box(2, 2), Box(2, 1), Box(2, 1))))
        // Four 1x1 items beside media fill its two rows.
        assertEquals(
            listOf(Cell(0, 0), Cell(2, 0), Cell(3, 0), Cell(2, 1), Cell(3, 1), Cell(0, 2)),
            L.pack(listOf(Box(2, 2), Box(1, 1), Box(1, 1), Box(1, 1), Box(1, 1), Box(1, 1))),
        )
        // 1x1 cards with tiles share one row; media starts below.
        assertEquals(
            listOf(Cell(0, 0), Cell(1, 0), Cell(2, 0), Cell(3, 0), Cell(0, 1)),
            L.pack(listOf(Box(1, 1), Box(1, 1), Box(1, 1), Box(1, 1), Box(2, 2))),
        )
    }

    @Test fun itemsNeverMoveBeforeThePreviousOne() {
        // The 1x1 after the 4x1 does not backfill the hole beside the first 1x1.
        assertEquals(listOf(Cell(0, 0), Cell(0, 1), Cell(0, 2)), L.pack(listOf(Box(1, 1), Box(4, 1), Box(1, 1))))
        assertEquals(listOf(Cell(0, 0)), L.pack(listOf(Box(9, 1))))
    }

    @Test fun rowHeightsFollowOneRowItemsAndStretchForTallerOnes() {
        val cells = listOf(Cell(0, 0), Cell(2, 0), Cell(2, 1))
        val boxes = listOf(Box(2, 2), Box(2, 1), Box(2, 1))
        assertEquals(listOf(100, 100), L.rowHeights(cells, boxes, intArrayOf(200, 100, 100), 90).toList())
        // A media taller than its rows extends the last one.
        assertEquals(listOf(100, 150), L.rowHeights(cells, boxes, intArrayOf(250, 100, 100), 90).toList())
        // Rows without one-row items use the unit.
        assertEquals(listOf(90, 90), L.rowHeights(listOf(Cell(0, 0)), listOf(Box(2, 2)), intArrayOf(120), 90).toList())
    }

    private val header = Entry(null, null)
    private val wifi = Entry("card:wifi", L.CARDS)
    private val cell = Entry("card:cell", L.CARDS)
    private val media = Entry(L.MEDIA, null)
    private val bright = Entry(L.BRIGHTNESS, null)
    private val volume = Entry(L.VOLUME, null)
    private val device = Entry(L.DEVICE, null)
    private val tileA = Entry("tile:a", L.TILES)
    private val tileB = Entry("tile:b", L.TILES)
    private val tileC = Entry("tile:c", L.TILES)
    private val divider = Entry(null, L.TILES)
    private val pool = Entry(null, L.TILES)
    private val footer = Entry(null, null)
    private val entries = listOf(header, wifi, cell, media, bright, volume, device, tileA, tileB, tileC, divider, pool, footer)

    @Test fun emptyOrderFollowsTheHost() {
        assertEquals((0..12).toList(), L.visualOrder(entries, emptyList()).toList())
        assertEquals(
            listOf("card:wifi", "card:cell", L.MEDIA, L.BRIGHTNESS, L.VOLUME, L.DEVICE, L.TILES),
            L.effectiveOrder(entries, emptyList()),
        )
    }

    @Test fun orderPlacesElementsAndPinnedTilesKeepingChromeInPlace() {
        val order = listOf("card:cell", "tile:b", "card:wifi", L.MEDIA, L.VOLUME, L.BRIGHTNESS, L.TILES, L.DEVICE)
        // header first, footer last; tile b leaves the grid; the pool follows the grid tiles.
        assertEquals(listOf(0, 2, 8, 1, 3, 5, 4, 7, 9, 10, 11, 6, 12), L.visualOrder(entries, order).toList())
    }

    @Test fun legacyOrdersExpandTheCardGroup() {
        val order = L.parseOrder("qscards,media,brightness,volume,devicecenter,qslist", legacyCards = "cell,wifi")
        assertEquals(listOf("card:cell", "card:wifi", "qscards", "media", "brightness", "volume", "devicecenter", "qslist"), order)
        assertEquals(listOf(0, 2, 1, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), L.visualOrder(entries, order).toList())
        // Unknown tokens are dropped; an unlisted element follows its host predecessor.
        assertEquals(listOf(0, 1, 2, 5, 6, 3, 4, 7, 8, 9, 10, 11, 12),
            L.visualOrder(entries, L.parseOrder("qscards,volume,junk,media,qslist")).toList())
    }

    @Test fun movesFollowListSemantics() {
        val order = L.effectiveOrder(entries, emptyList())
        val grid = listOf("tile:a", "tile:b", "tile:c")
        // Volume up onto media: takes media's slot.
        assertEquals(
            listOf("card:wifi", "card:cell", L.VOLUME, L.MEDIA, L.BRIGHTNESS, L.DEVICE, L.TILES),
            L.move(order, grid, L.VOLUME, L.MEDIA, sourceFirst = false)!!.order,
        )
        // A grid tile up onto the cell card is pinned before it.
        assertEquals(
            listOf("card:wifi", "tile:b", "card:cell", L.MEDIA, L.BRIGHTNESS, L.VOLUME, L.DEVICE, L.TILES),
            L.move(order, grid, "tile:b", "card:cell", sourceFirst = false)!!.order,
        )
        // Grid tile onto grid tile is the host's own move.
        assertNull(L.move(order, grid, "tile:a", "tile:c", sourceFirst = true))
        // The device center down onto tile b: tiles a and b are pinned, the device lands after b.
        assertEquals(
            listOf("card:wifi", "card:cell", L.MEDIA, L.BRIGHTNESS, L.VOLUME, "tile:a", "tile:b", L.DEVICE, L.TILES),
            L.move(order, grid, L.DEVICE, "tile:b", sourceFirst = true)!!.order,
        )
        // A pinned tile dropped back on the grid is unpinned and handed to the host mover.
        val pinned = listOf("card:wifi", "tile:b", "card:cell", L.TILES)
        val back = L.move(pinned, listOf("tile:a", "tile:c"), "tile:b", "tile:c", sourceFirst = true)!!
        assertTrue(back.thenStock)
        assertEquals(listOf("card:wifi", "card:cell", L.TILES), back.order)
    }

    @Test fun pruneDropsRemovedTilesAndOrderRoundTrips() {
        val order = listOf("card:wifi", "tile:a", "tile:gone", L.TILES)
        assertEquals(listOf("card:wifi", "tile:a", L.TILES), L.prune(order, setOf("tile:a")))
        assertEquals(order, L.parseOrder(L.writeOrder(order)))
    }
}
