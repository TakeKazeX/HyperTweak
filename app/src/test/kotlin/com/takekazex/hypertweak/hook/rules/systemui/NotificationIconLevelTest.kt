package com.takekazex.hypertweak.hook.rules.systemui

import com.takekazex.hypertweak.hook.rules.systemui.notification.NotificationModelCopy
import com.takekazex.hypertweak.settings.contract.NotificationIconLevel

import com.takekazex.hypertweak.settings.contract.SystemUiSettingsKeys

import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups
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

    @Test fun resettingModeDeliversTheDefaultToSystemUi() {
        val key = SystemUiSettingsKeys.KEY_NOTIFICATION_ICON_FILTER_MODE
        val group = RuntimeSettingsGroups.NOTIFICATION_ICONS
        assertEquals(setOf(group), RuntimeSettingsGroups.affected(key))
        assertEquals(mapOf(key to 0), RuntimeSettingsGroups.subset("com.android.systemui", mapOf(key to 0)))
        assertTrue(RuntimeSettingsGroups.subset("com.android.settings", mapOf(key to 0)).isEmpty())
    }

    private class Model(val key: String, val rank: Int, val silent: Boolean, val icon: Any)
    @Test fun changedClassificationCopiesThePublishedModelAndRetainsItsNativeData() {
        val original = Model("notification-key", 3, false, Any())
        val field = Model::class.java.getDeclaredField("silent").apply { isAccessible = true }
        val copier = NotificationModelCopy(Model::class.java, field)
        val copy = copier.withFlag(original, true) as Model
        assertFalse(original.silent)
        assertTrue(copy.silent)
        assertNotSame(original, copy)
        assertSame(original.icon, copy.icon)
        assertEquals(original.key, copy.key)
        assertEquals(original.rank, copy.rank)
        assertSame(original, copier.withFlag(original, false))
    }
}
