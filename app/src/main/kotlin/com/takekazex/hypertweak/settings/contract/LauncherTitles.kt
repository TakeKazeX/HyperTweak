package com.takekazex.hypertweak.settings.contract

/** One flattened launcher component and single-line title per row. */
internal object LauncherTitles {
    const val MAX_UNITS = 16384
    const val MAX_TITLE = 64

    fun decode(raw: String): Map<String, String>? {
        if (raw.isEmpty()) return emptyMap()
        if (raw.length > MAX_UNITS) return null
        val result = linkedMapOf<String, String>()
        for (line in raw.split('\n')) {
            val component = line.substringBefore('\t')
            val title = line.substringAfter('\t', "")
            val slash = component.indexOf('/')
            if (slash <= 0 || slash == component.lastIndex || slash != component.lastIndexOf('/') ||
                component.any { it <= ' ' } || title.isBlank() || title.length > MAX_TITLE ||
                title.any { it.isISOControl() } || result.put(component, title) != null) return null
        }
        return result
    }

    fun encode(entries: Map<String, String>): String =
        entries.entries.joinToString("\n") { (component, title) -> "$component\t$title" }

    // HYOS Bundle_get_i64 is a borrowed primitive read. Pack four UTF-16 units per extra.
    fun words(raw: String): LongArray = LongArray((raw.length + 3) / 4).also { words ->
        raw.forEachIndexed { index, ch ->
            val slot = index / 4
            words[slot] = words[slot] or (ch.code.toLong() shl (16 * (index % 4)))
        }
    }
}
