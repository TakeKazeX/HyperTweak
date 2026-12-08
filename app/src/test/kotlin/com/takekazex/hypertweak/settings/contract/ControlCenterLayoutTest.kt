package com.takekazex.hypertweak.settings.contract

import com.takekazex.hypertweak.settings.contract.ControlCenterLayout.Box
import com.takekazex.hypertweak.settings.contract.ControlCenterLayout.Cell
import com.takekazex.hypertweak.settings.contract.ControlCenterLayout.Entry
import org.junit.Assert.assertEquals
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

    @Test fun orderPlacesElementsAndPinnedTilesKeepingChromeInPlace() {
        val order = listOf("card:cell", "tile:b", "card:wifi", L.MEDIA, L.VOLUME, L.BRIGHTNESS, L.TILES, L.DEVICE)
        // header first, footer last; tile b leaves the grid; the pool follows the grid tiles.
        assertEquals(listOf(0, 2, 8, 1, 3, 5, 4, 7, 9, 10, 11, 6, 12), L.visualOrder(entries, order).toList())
    }

}
