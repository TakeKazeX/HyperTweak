package com.takekazex.hypertweak.settings.contract

/** Two three-bit choices carried atomically through the native settings snapshot. */
internal object BottomCornerActions {
    const val FOLLOW_SYSTEM = 0
    const val OFF = 1
    const val DEFAULT_ASSISTANT = 2
    const val GOOGLE_LENS = 3
    const val CIRCLE_TO_SEARCH = 4

    fun action(packed: Int, right: Boolean): Int = (packed ushr if (right) 3 else 0) and 7

    fun valid(packed: Int): Boolean =
        packed in 0..63 && action(packed, false) <= CIRCLE_TO_SEARCH &&
            action(packed, true) <= CIRCLE_TO_SEARCH

    fun withAction(packed: Int, right: Boolean, action: Int): Int {
        val shift = if (right) 3 else 0
        return (packed and (7 shl shift).inv()) or (action shl shift)
    }

    fun uses(packed: Int, choice: Int): Boolean = action(packed, false) == choice || action(packed, true) == choice
}
