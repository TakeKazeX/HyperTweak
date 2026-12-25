package com.takekazex.hypertweak.hook.rules.module

/** Where the module entry goes in the Settings home list; adjacent rows with one group share a card. */
internal object SettingsHeaderPlacement {
    data class Row(val id: Long, val group: Int) {
        /** Settings' own rows carry its `R.id` values; entries added by modules use other ids. */
        val native: Boolean get() = id ushr 24 == 0x7fL
    }

    data class Placement(val index: Int, val group: Int)

    /** Right below [anchorId] in its card, or null when the current list has no such row. */
    fun top(rows: List<Row>, anchorId: Long): Placement? {
        val index = rows.indexOfFirst { it.id == anchorId }
        return if (index < 0) null else Placement(index + 1, rows[index].group)
    }

    /**
     * Below the last entry another module placed after [lowerHalfId], in that entry's card. Without
     * one, the end of the list in a new card.
     */
    fun bottom(rows: List<Row>, lowerHalfId: Long): Placement? {
        if (rows.isEmpty()) return null
        val start = rows.indexOfFirst { it.id == lowerHalfId }
        val module = rows.indexOfLast { !it.native }
        return if (start in 0 until module) {
            Placement(module + 1, rows[module].group)
        } else {
            Placement(rows.size, rows.maxOf(Row::group) + 1)
        }
    }
}
