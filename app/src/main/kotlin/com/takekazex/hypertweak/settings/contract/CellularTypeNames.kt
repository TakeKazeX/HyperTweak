package com.takekazex.hypertweak.settings.contract

/**
 * Per-network-type overrides for the host's `OperatorConfig.mobileTypeName` table.
 *
 * SystemUI looks the type label up as `mobileTypeName[miuiDataType]`, a fixed 15-entry table
 * (`data_type_name_default_key/value`, then the MCC/MNC overlays). The stacked per-row labels read
 * the same text back through `getShowName`, so one table rewrite covers every surface.
 *
 * Stored form of [IconSettingsKeys.KEY_ICON_CELLULAR_TYPE_CUSTOM_VAL]:
 * - one value without commas: the legacy "every type" override, still honoured;
 * - exactly [SIZE] comma-separated entries: one per index, an empty entry keeps the host text.
 * Anything else is rejected and the host table stays untouched.
 */
object CellularTypeNames {
    const val SIZE = 15

    /** An editable host type. [label] is the network technology, [hostDefault] the stock text. */
    data class Type(val index: Int, val label: String, val hostDefault: String)

    /**
     * Indices the host actually reaches through `MiuiDataType` (com.miui TelephonyIcons) and the
     * voice-type fallback. Index 0 (no type) and 9 (no icon group maps to it) are left out.
     */
    val types: List<Type> = listOf(
        Type(1, "2G (GPRS)", "G"),
        Type(2, "2G (EDGE)", "E"),
        Type(8, "CDMA 1X", ""),
        Type(3, "3G", "3G"),
        Type(4, "3G (HSPA)", "H"),
        Type(5, "3G (HSPA+)", "H+"),
        Type(6, "4G", "4G"),
        Type(7, "4G+", "4G+"),
        Type(14, "4.5G (LTE-A Pro)", "5G"),
        Type(10, "5G NSA", "5G"),
        Type(11, "5G SA", "5G"),
        Type(12, "5G SA CA", "5G+"),
        Type(13, "5G-A", "5GA"),
    )

    /** Per-index overrides; null keeps the host text. Null overall when nothing is overridden. */
    fun parse(stored: String): List<String?>? {
        val value = stored.trim()
        if (value.isEmpty()) return null
        val parts = value.split(',').map(::clean)
        val overrides = when (parts.size) {
            1 -> List(SIZE) { parts[0] }
            SIZE -> parts
            else -> return null
        }.map { it.ifEmpty { null } }
        return overrides.takeIf { list -> list.any { it != null } }
    }

    /** The stored form of [overrides] (indexed by host index); empty when nothing is overridden. */
    fun encode(overrides: List<String?>): String {
        val entries = List(SIZE) { index -> overrides.getOrNull(index)?.let(::clean).orEmpty() }
        return if (entries.all(String::isEmpty)) "" else entries.joinToString(",")
    }

    /** [stored] with the override at [index] replaced by [text] (blank keeps the host text). */
    fun withOverride(stored: String, index: Int, text: String): String {
        require(index in 0 until SIZE)
        val current = parse(stored) ?: List(SIZE) { null }
        return encode(current.toMutableList().also { it[index] = clean(text).ifEmpty { null } })
    }

    /** The host table with [overrides] applied; null when the host table has an unknown shape. */
    fun apply(host: List<*>, overrides: List<String?>): List<String>? {
        if (host.size != SIZE || host.any { it !is String }) return null
        return host.mapIndexed { index, name -> overrides.getOrNull(index) ?: name as String }
    }

    /** Separators and control characters cannot be stored inside one entry. */
    fun clean(text: String): String = text.filterNot { it == ',' || it.isISOControl() }.trim()
}
