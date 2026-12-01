package com.takekazex.hypertweak.settings.contract

/**
 * Control Center Sizes (控制中心尺寸): storage format and presets shared by the settings page, the
 * corner-radius preview and the plugin hook.
 *
 * A size is stored as a `CxR` token: columns × rows of the 4-column main panel grid. Empty means
 * "follow system". [ControlCenterLayout] places the items in two dimensions. Each element offers
 * only presets its host view can actually draw:
 *
 * - big cards keep one row; one column uses the host's own shrink card style;
 * - sliders are 1×2 (stock), 1×1, or 2×1 turned horizontal;
 * - the media player's 4×1 is the host's own wide layout;
 * - the device center height belongs to its own expand animation, so it only changes columns.
 *
 * Tokens written by older builds still load: a token that is not a preset maps to the preset with
 * the same column count and the nearest row count, or to "follow system" when no preset has
 * that column count.
 */
object ControlCenterSizes {
    const val COLUMNS = 4
    private const val MAX_ROWS = 4

    data class Size(val cols: Int, val rows: Int) {
        val token: String get() = "${cols}x$rows"
    }

    enum class Element(val stock: Size, val presets: List<Size>) {
        CARD(Size(2, 1), listOf(Size(1, 1), Size(2, 1), Size(4, 1))),
        SLIDER(Size(1, 2), listOf(Size(1, 1), Size(1, 2), Size(2, 1))),
        MEDIA(Size(2, 2), listOf(Size(2, 2), Size(4, 1), Size(4, 2))),
        DEVICE(Size(4, 1), listOf(Size(2, 1), Size(3, 1), Size(4, 1))),
    }

    /** Card specs the size page lists; the host keeps these as cards on OS4. */
    val CARD_SPECS = listOf("wifi", "cell", "bt", "vowifi1", "vowifi2")

    /** Parses a `CxR` token; null when blank, malformed or outside the grid. */
    fun parse(raw: String?): Size? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.trim().lowercase().split('x')
        if (parts.size != 2) return null
        val cols = parts[0].trim().toIntOrNull() ?: return null
        val rows = parts[1].trim().toIntOrNull() ?: return null
        if (cols !in 1..COLUMNS || rows !in 1..MAX_ROWS) return null
        return Size(cols, rows)
    }

    /** The preset a stored token selects for [element]; null means follow system. */
    fun resolve(element: Element, raw: String?): Size? {
        val size = parse(raw) ?: return null
        if (size in element.presets) return size
        return element.presets
            .filter { it.cols == size.cols }
            .minByOrNull { kotlin.math.abs(it.rows - size.rows) }
    }

    /** Reads the `spec=CxR,...` card map; entries that select no preset are dropped. */
    fun parseCardSizes(raw: String?): Map<String, Size> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, Size>()
        raw.split(',').forEach { entry ->
            val idx = entry.indexOf('=')
            if (idx <= 0) return@forEach
            val spec = entry.substring(0, idx).trim().lowercase()
            val size = resolve(Element.CARD, entry.substring(idx + 1)) ?: return@forEach
            if (spec.isNotEmpty()) result[spec] = size
        }
        return result
    }

    fun writeCardSizes(sizes: Map<String, Size>): String =
        sizes.entries.joinToString(",") { (spec, size) -> "$spec=${size.token}" }

    /** Returns [raw] with [spec] set to [size], or removed when [size] is null. */
    fun withCardSize(raw: String?, spec: String, size: Size?): String {
        val sizes = LinkedHashMap(parseCardSizes(raw))
        val key = spec.trim().lowercase()
        if (size == null) sizes.remove(key) else sizes[key] = size
        return writeCardSizes(sizes)
    }

    /** Reads the comma-separated quick-switch specs rendered as cards. */
    fun parseSpecs(raw: String?): Set<String> =
        raw.orEmpty().split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toCollection(LinkedHashSet())

    /** The host's added quick switches setting (`Settings.Secure.QS_TILES`). */
    const val HOST_TILES_KEY = "sysui_qs_tiles"

    /**
     * The quick switches in the host's tile list that can be drawn as cards, in panel order and
     * original case (custom tiles name their component). Big cards and the edit entry are left out.
     */
    fun parseHostTiles(raw: String?): List<String> =
        raw.orEmpty().split(',').map { it.trim() }
            .filter { it.isNotEmpty() && it.lowercase() != "edit" && it.lowercase() !in CARD_SPECS }
            .distinctBy { it.lowercase() }

    /** The tile service a `custom(pkg/cls)` spec names, as `pkg/cls`; null for host tiles. */
    fun customTileComponent(spec: String): String? =
        spec.trim().takeIf { it.startsWith("custom(", ignoreCase = true) && it.endsWith(")") }
            ?.substring("custom(".length, spec.trim().length - 1)?.takeIf { '/' in it }

    /** A slider wider than tall is drawn horizontally. */
    fun isHorizontal(size: Size?): Boolean = size != null && size.cols > size.rows

    fun writeSpecs(specs: Collection<String>): String =
        specs.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().joinToString(",")
}
