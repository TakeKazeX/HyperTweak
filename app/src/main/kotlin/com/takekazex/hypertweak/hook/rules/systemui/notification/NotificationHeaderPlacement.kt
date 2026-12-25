package com.takekazex.hypertweak.hook.rules.systemui.notification

import com.takekazex.hypertweak.settings.contract.NotificationHeaderModel

/**
 * Pure geometry for the customized header. The host lays its rows out start- and bottom-anchored
 * and swaps the clock's text size and weight mid-expansion, so every value here is expressed for
 * the text at its status-bar and expanded sizes, never for the view's momentary layout width.
 */
internal object NotificationHeaderPlacement {
    data class ClockX(val visualLeft: Float, val anchorTravel: Float)

    /** Vertical offsets at full expansion, relative to the host's own rows. */
    data class Rest(val clockShift: Float, val dateShift: Float, val extraHeight: Float) {
        companion object { val NATIVE = Rest(0f, 0f, 0f) }
    }

    data class Rows(
        val clockBaseline: Float,
        val clockInkHeight: Float,
        /** Extra space the enlarged font adds below the baseline compared with the stock size. */
        val clockDescentGrowth: Float,
        val dateTop: Float,
        val dateBottom: Float,
        val dateBaseline: Float,
        val showTime: Boolean,
        val showDate: Boolean
    )

    /** The physical point of the text (0 left, 1 right) that alignment keeps fixed. */
    fun anchorFraction(alignment: Int, rtl: Boolean): Float =
        when (NotificationHeaderModel.normalizeAlignment(alignment)) {
            NotificationHeaderModel.ALIGN_CENTER -> 0.5f
            NotificationHeaderModel.ALIGN_END -> if (rtl) 0f else 1f
            else -> if (rtl) 1f else 0f
        }

    fun lerp(from: Float, to: Float, progress: Float): Float = from + (to - from) * progress

    /**
     * Moves the clock from the status-bar clock ([startLeft]) to its aligned resting place.
     * [ClockX.anchorTravel] is the remaining distance of the anchor at progress 0, which the date follows.
     */
    fun clockX(
        startLeft: Float,
        startWidth: Float,
        restWidth: Float,
        contentLeft: Float,
        contentWidth: Float,
        fraction: Float,
        progress: Float
    ): ClockX {
        val restLeft = contentLeft + (contentWidth - restWidth) * fraction
        return ClockX(
            visualLeft = lerp(startLeft, restLeft, progress),
            anchorTravel = (startLeft + startWidth * fraction) - (restLeft + restWidth * fraction)
        )
    }

    /** Stacks upward from the host's last row and only grows downward when [safeTop] is reached. */
    fun rest(rows: Rows, dateAboveTime: Boolean, safeTop: Float, gap: Float): Rest {
        var clockShift = rows.clockDescentGrowth
        var dateShift = 0f
        val top: Float
        if (dateAboveTime && rows.showTime && rows.showDate) {
            clockShift = rows.dateBaseline - rows.clockBaseline
            dateShift = rows.dateBaseline - rows.clockInkHeight - gap - rows.dateBottom
            top = rows.dateTop + dateShift
        } else {
            top = if (rows.showTime) rows.clockBaseline + clockShift - rows.clockInkHeight else rows.dateTop
        }
        val overflow = (safeTop - top).coerceAtLeast(0f)
        return Rest(clockShift + overflow, dateShift + overflow, overflow)
    }
}
