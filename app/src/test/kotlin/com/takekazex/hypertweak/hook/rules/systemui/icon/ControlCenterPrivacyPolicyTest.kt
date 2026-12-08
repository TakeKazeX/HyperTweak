package com.takekazex.hypertweak.hook.rules.systemui.icon

import com.takekazex.hypertweak.settings.contract.ControlCenterPrivacyPolicy

import org.junit.Assert.assertEquals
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

}
