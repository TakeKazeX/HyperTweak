package com.takekazex.hypertweak.hook.rules.systemui.icon

import com.takekazex.hypertweak.settings.contract.ControlCenterPrivacyPolicy
import com.takekazex.hypertweak.settings.contract.PrivacyIndicatorPolicy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlCenterPrivacyPolicyTest {
    private fun app(uid: Int, pkg: String, label: String, active: Boolean = true) =
        ControlCenterPrivacyPolicy.App(uid, pkg, label, active)

    @Test fun `camera and microphone from the same app produce one name`() {
        assertEquals("Camera & Maps", ControlCenterPrivacyPolicy.names(listOf(
            app(10001, "camera", "Camera"), app(10001, "camera", "Camera"),
            app(10002, "maps", "Maps")), "Native"))
    }

    @Test fun `stopped permission remains until exact fifteen second deadline`() {
        val stopped = ControlCenterPrivacyPolicy.App(10001, "recorder", "Recorder", false,
            ControlCenterPrivacyPolicy.Permission.MICROPHONE, 1000)
        val retained = ControlCenterPrivacyPolicy.presentation(listOf(stopped), "Native", 15999)
        assertEquals("Recorder", retained.names)
        assertEquals(setOf(ControlCenterPrivacyPolicy.Permission.MICROPHONE), retained.permissions)
        assertEquals(16000L, retained.nextExpiryMs)
        val expired = ControlCenterPrivacyPolicy.presentation(listOf(stopped), "Native", 16000)
        assertEquals(emptySet<ControlCenterPrivacyPolicy.Permission>(), expired.permissions)
        assertEquals(null, expired.nextExpiryMs)
    }

    @Test fun `privacy indicator policy enforces mode normalization and per-app status bar exclusion`() {
        assertEquals(PrivacyIndicatorPolicy.MODE_DEFAULT, PrivacyIndicatorPolicy.normalizeMode(-1))
        assertEquals(PrivacyIndicatorPolicy.MODE_DEFAULT, PrivacyIndicatorPolicy.normalizeMode(99))
        assertEquals(PrivacyIndicatorPolicy.MODE_CONTROL_CENTER_ONLY, PrivacyIndicatorPolicy.normalizeMode(1))
        assertEquals(PrivacyIndicatorPolicy.MODE_STATUS_BAR_ONLY, PrivacyIndicatorPolicy.normalizeMode(2))

        assertFalse(PrivacyIndicatorPolicy.isHookActive(PrivacyIndicatorPolicy.MODE_DEFAULT, emptySet()))
        assertTrue(PrivacyIndicatorPolicy.isHookActive(PrivacyIndicatorPolicy.MODE_DEFAULT, setOf("com.example.a")))
        assertTrue(PrivacyIndicatorPolicy.isHookActive(PrivacyIndicatorPolicy.MODE_CONTROL_CENTER_ONLY, emptySet()))
        assertTrue(PrivacyIndicatorPolicy.isHookActive(PrivacyIndicatorPolicy.MODE_STATUS_BAR_ONLY, emptySet()))

        assertFalse(PrivacyIndicatorPolicy.shouldSuppressControlCenter(PrivacyIndicatorPolicy.MODE_DEFAULT))
        assertFalse(PrivacyIndicatorPolicy.shouldSuppressControlCenter(PrivacyIndicatorPolicy.MODE_CONTROL_CENTER_ONLY))
        assertTrue(PrivacyIndicatorPolicy.shouldSuppressControlCenter(PrivacyIndicatorPolicy.MODE_STATUS_BAR_ONLY))

        val excluded = setOf("com.example.mic")
        assertTrue(PrivacyIndicatorPolicy.shouldSuppressStatusBar(
            PrivacyIndicatorPolicy.MODE_CONTROL_CENTER_ONLY, emptySet(), emptySet()
        ))
        assertFalse(PrivacyIndicatorPolicy.shouldSuppressStatusBar(
            PrivacyIndicatorPolicy.MODE_DEFAULT, excluded, emptySet()
        ))
        assertTrue(PrivacyIndicatorPolicy.shouldSuppressStatusBar(
            PrivacyIndicatorPolicy.MODE_DEFAULT, excluded, setOf("com.example.mic")
        ))
        assertFalse(PrivacyIndicatorPolicy.shouldSuppressStatusBar(
            PrivacyIndicatorPolicy.MODE_DEFAULT, excluded, setOf("com.example.mic", "com.example.camera")
        ))
        assertTrue(PrivacyIndicatorPolicy.shouldSuppressStatusBar(
            PrivacyIndicatorPolicy.MODE_STATUS_BAR_ONLY, excluded, setOf("com.example.mic")
        ))
        assertFalse(PrivacyIndicatorPolicy.shouldSuppressStatusBar(
            PrivacyIndicatorPolicy.MODE_STATUS_BAR_ONLY, excluded, setOf("com.example.camera")
        ))
    }

}
