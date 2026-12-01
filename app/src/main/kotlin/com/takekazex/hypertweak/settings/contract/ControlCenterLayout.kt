package com.takekazex.hypertweak.settings.contract

/**
 * Control-center main panel layout: the stored item order and the two-dimensional grid packing
 * shared by the plugin hook and the settings previews.
 *
 * **Order.** [SystemUiSettingsKeys.KEY_CC_MAIN_CONTENT_ORDER] holds comma-separated tokens:
 * - single elements: `card:<spec>`, `media`, `brightness`, `volume`, `devicecenter`, and
 *   `tile:<spec>` for an added quick switch pulled out of the tile grid;
 * - groups: [CARDS] stands for every card not listed by itself (older builds stored only the
 *   group plus [SystemUiSettingsKeys.KEY_CC_TOP_CARD_ORDER]); [TILES] stands for the tile grid:
 *   every added tile not listed by itself, in the host's own tile order, then the edit-mode pool.
 *
 * An empty order follows the host. Items the order does not name keep their place after the
 * item that precedes them in host order, so a new card or a newly available element shows up
 * where the host puts it.
 *
 * **Packing.** Items fill a grid of [COLUMNS] columns in reading order. Each item takes the
 * first free cell at or after the previous item's cell where its columns and rows fit, so short
 * items stack beside a taller one (two 2×1 sliders next to a 2×2 media player). An item never
 * moves back before the previous one, which keeps the order the user arranged.
 */
object ControlCenterLayout {
    const val COLUMNS = 4

    const val CARDS = "qscards"
    const val TILES = "qslist"
    const val MEDIA = "media"
    const val BRIGHTNESS = "brightness"
    const val VOLUME = "volume"
    const val DEVICE = "devicecenter"

    private const val CARD_PREFIX = "card:"
    private const val TILE_PREFIX = "tile:"
    private val NAMED = setOf(CARDS, TILES, MEDIA, BRIGHTNESS, VOLUME, DEVICE)

    fun card(spec: String): String = CARD_PREFIX + spec.trim().lowercase()
    fun tile(spec: String): String = TILE_PREFIX + spec.trim().lowercase()
    fun isTile(token: String): Boolean = token.startsWith(TILE_PREFIX)

    private fun valid(token: String): Boolean =
        token in NAMED ||
            (token.startsWith(CARD_PREFIX) && token.length > CARD_PREFIX.length) ||
            (token.startsWith(TILE_PREFIX) && token.length > TILE_PREFIX.length)

    /**
     * Reads a stored order. A legacy [CARDS] entry is preceded by the cards of [legacyCards]
     * (the old top-card order), so an order saved by an older build keeps its card order.
     */
    fun parseOrder(raw: String?, legacyCards: String? = null): List<String> {
        val result = LinkedHashSet<String>()
        val cards = legacyCards.orEmpty().split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        raw.orEmpty().split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.forEach { token ->
            if (token == CARDS) cards.forEach { result += card(it) }
            if (valid(token)) result += token
        }
        return result.toList()
    }

    fun writeOrder(order: List<String>): String = order.distinct().joinToString(",")

    /** Drops quick switches that are no longer added; they return to the tile grid when re-added. */
    fun prune(order: List<String>, addedTiles: Set<String>): List<String> =
        order.filter { !isTile(it) || it in addedTiles }

    /**
     * One adapter item. [token] names a placeable element (null for chrome such as spacers,
     * dividers and pool tiles); [group] is the content group it belongs to ([CARDS], [TILES]).
     */
    data class Entry(val token: String?, val group: String?)

    private class Unit(val key: String, val listed: Boolean) {
        val positions = mutableListOf<Int>()
    }

    private class Arrangement(val prefix: List<Int>, val units: List<Unit>, val suffix: List<Int>)

    /** Expands [CARDS] into the present cards not listed by themselves, in host order. */
    private fun normalize(order: List<String>, entries: List<Entry>): List<String> {
        val at = order.indexOf(CARDS)
        if (at < 0) return order
        val listed = order.toSet()
        val cards = entries.filter { it.group == CARDS && it.token != null && it.token !in listed }.mapNotNull { it.token }.distinct()
        return order.subList(0, at) + cards + order.subList(at + 1, order.size)
    }

    private fun arrange(entries: List<Entry>, stored: List<String>): Arrangement {
        val order = normalize(stored, entries)
        val rank = order.withIndex().associate { it.value to it.index }
        val managed = entries.indices.filter { entries[it].token != null || entries[it].group != null }
        if (managed.isEmpty()) return Arrangement(entries.indices.toList(), emptyList(), emptyList())
        val first = managed.first()
        val last = managed.last()
        val units = mutableListOf<Unit>()
        val unitOf = IntArray(entries.size) { -1 }
        val groupUnits = HashMap<String, Int>()
        fun newUnit(key: String, listed: Boolean): Int { units += Unit(key, listed); return units.size - 1 }
        var previous = -1
        for (p in first..last) {
            val e = entries[p]
            val u = when {
                e.token != null && e.token in rank -> newUnit(e.token, true)
                // The tile grid stays one unit in host order; only pinned tiles leave it.
                e.group == TILES || (e.group != null && e.group in rank) ->
                    groupUnits.getOrPut(e.group) { newUnit(e.group, e.group in rank) }
                e.token != null -> newUnit(e.token, false)
                previous >= 0 -> previous
                else -> newUnit("#$p", false)
            }
            units[u].positions += p
            unitOf[p] = u
            previous = u
        }
        val placed = units.withIndex().filter { it.value.listed }.sortedBy { rank.getValue(it.value.key) }
            .map { it.index }.toMutableList()
        units.indices.filter { !units[it].listed }.forEach { u ->
            val start = units[u].positions.first()
            val before = if (start > first) unitOf[start - 1] else -1
            val at = placed.indexOf(before)
            placed.add(if (at < 0) 0 else at + 1, u)
        }
        return Arrangement((0 until first).toList(), placed.map { units[it] }, ((last + 1) until entries.size).toList())
    }

    /** Adapter positions in the order they are placed on the grid. */
    fun visualOrder(entries: List<Entry>, order: List<String>): IntArray {
        val a = arrange(entries, order)
        return (a.prefix + a.units.flatMap { it.positions } + a.suffix).toIntArray()
    }

    /** The order as currently shown, with every present element and the [TILES] group named. */
    fun effectiveOrder(entries: List<Entry>, order: List<String>): List<String> =
        arrange(entries, order).units.map { it.key }.filter { !it.startsWith("#") }

    /** A reorder for the stored order; [thenStock] asks the host to place the tile in its grid. */
    data class Move(val order: List<String>, val thenStock: Boolean)

    /**
     * Places [source] at [target]'s slot, like a list move: it lands after the target when it
     * came from before it ([sourceFirst]), else before it. [order] is the [effectiveOrder];
     * [gridTiles] are the tile grid's own tiles in visual order. Returns null when the host's own
     * tile mover handles the move (both are grid tiles) or the move is not possible.
     *
     * - target in the order: the source (a grid tile becomes a pinned `tile:` entry) moves there;
     * - a pinned tile onto a grid tile: it is unpinned and the host moves it within its grid;
     * - another element onto a grid tile: the grid tiles before the slot are pinned in place so
     *   the element lands exactly there, and the rest of the grid keeps the host order.
     */
    fun move(order: List<String>, gridTiles: List<String>, source: String, target: String, sourceFirst: Boolean): Move? {
        if (source == target) return null
        val sourceInGrid = isTile(source) && source !in order
        val targetInGrid = isTile(target) && target !in order
        if (sourceInGrid && targetInGrid) return null
        val base = order.toMutableList()
        base.remove(source)
        if (!targetInGrid) {
            val at = base.indexOf(target)
            if (at < 0) return null
            base.add(if (sourceFirst) at + 1 else at, source)
            return Move(base, thenStock = false)
        }
        if (isTile(source)) return Move(base, thenStock = true)
        val t = gridTiles.indexOf(target)
        if (t < 0) return null
        var at = base.indexOf(TILES)
        if (at < 0) {
            base += TILES
            at = base.size - 1
        }
        base.addAll(at, gridTiles.subList(0, if (sourceFirst) t + 1 else t) + source)
        return Move(base.distinct(), thenStock = false)
    }

    data class Box(val cols: Int, val rows: Int)
    data class Cell(val col: Int, val row: Int)

    /** Packs [boxes] in order (see the class comment). Widths are clamped to [columns]. */
    fun pack(boxes: List<Box>, columns: Int = COLUMNS): List<Cell> {
        val taken = ArrayList<BooleanArray>()
        fun free(row: Int, col: Int, cols: Int, rows: Int): Boolean {
            for (r in row until row + rows) {
                val line = taken.getOrNull(r) ?: continue
                for (c in col until col + cols) if (line[c]) return false
            }
            return true
        }
        var anchor = 0
        return boxes.map { box ->
            val cols = box.cols.coerceIn(1, columns)
            val rows = box.rows.coerceAtLeast(1)
            var index = anchor
            while (true) {
                val row = index / columns
                val col = index % columns
                if (col + cols <= columns && free(row, col, cols, rows)) break
                index++
            }
            val row = index / columns
            val col = index % columns
            while (taken.size < row + rows) taken += BooleanArray(columns)
            for (r in row until row + rows) for (c in col until col + cols) taken[r][c] = true
            anchor = index
            Cell(col, row)
        }
    }

    /**
     * Pixel height of every grid row. A row is as tall as its tallest one-row item ([unit] when
     * it has none); a taller item that does not fit its rows extends its last row.
     */
    fun rowHeights(cells: List<Cell>, boxes: List<Box>, natural: IntArray, unit: Int): IntArray {
        val count = cells.indices.maxOfOrNull { cells[it].row + boxes[it].rows.coerceAtLeast(1) } ?: 0
        val heights = IntArray(count)
        cells.indices.filter { boxes[it].rows <= 1 }.forEach { i ->
            heights[cells[i].row] = maxOf(heights[cells[i].row], natural[i])
        }
        for (r in heights.indices) if (heights[r] == 0) heights[r] = unit
        cells.indices.filter { boxes[it].rows > 1 }.sortedBy { boxes[it].rows }.forEach { i ->
            val first = cells[i].row
            val last = first + boxes[i].rows - 1
            val have = (first..last).sumOf { heights[it] }
            if (natural[i] > have) heights[last] += natural[i] - have
        }
        return heights
    }
}
