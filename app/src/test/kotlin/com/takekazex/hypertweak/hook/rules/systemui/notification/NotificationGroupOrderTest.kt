package com.takekazex.hypertweak.hook.rules.systemui.notification

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationGroupOrderTest {
    @Test fun preservesFirstAppearanceAndInAppOrderAcrossBoundaries() {
        val rows = mutableListOf("B1", "A1", "B2", "C1", "A2", "work", "A3", "B3", "quiet", "bundle", "B4")
        orderNotifications(rows) {
            when (it) {
                "bundle" -> null
                "work" -> NotificationPosition(1, 10, "A")
                "quiet" -> NotificationPosition(2, 0, "A")
                else -> NotificationPosition(1, 0, it.take(1))
            }
        }
        assertEquals(listOf("B1", "B2", "A1", "A2", "C1", "work", "A3", "B3", "quiet", "bundle", "B4"), rows)
    }
}
