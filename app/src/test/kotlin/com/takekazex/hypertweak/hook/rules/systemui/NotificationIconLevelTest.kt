package com.takekazex.hypertweak.hook.rules.systemui

import com.takekazex.hypertweak.settings.contract.NotificationIconLevel

import org.junit.Assert.*
import org.junit.Test

class NotificationIconLevelTest {
    @Test fun eachLevelHidesOnlyImportanceBelowIt() {
        for (importance in 0..5) {
            assertNull(NotificationIconLevel.silent(importance, NotificationIconLevel.NATIVE))
            assertEquals(importance < 2, NotificationIconLevel.silent(importance, NotificationIconLevel.HIDE_MIN))
            assertEquals(importance < 3, NotificationIconLevel.silent(importance, NotificationIconLevel.HIDE_LOW))
            assertEquals(importance < 4, NotificationIconLevel.silent(importance, NotificationIconLevel.HIGH_ONLY))
        }
        assertNull(NotificationIconLevel.silent(-1000, NotificationIconLevel.HIGH_ONLY))
    }

    @Test fun storedValuesNormalizeAndTheOldAospModeKeepsItsMeaning() {
        NotificationIconLevel.OPTIONS.forEach { assertEquals(it, NotificationIconLevel.normalize(it)) }
        assertEquals(NotificationIconLevel.HIDE_LOW, NotificationIconLevel.normalize(1))
        assertEquals(NotificationIconLevel.NATIVE, NotificationIconLevel.normalize(6))
        assertEquals(NotificationIconLevel.NATIVE, NotificationIconLevel.normalize(-1))
    }

}
