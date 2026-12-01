package com.takekazex.hypertweak.hook.rules.systemui.icon

import com.takekazex.hypertweak.settings.contract.SignalArtworkStyle

import org.junit.Assert.*
import org.junit.Test

class SignalArtworkStyleTest {
    @Test fun newNumberingNeverReinterpretsLegacyIds() {
        assertEquals(SignalArtworkStyle.HYPEROS3, SignalArtworkStyle.fromStored(0))
        assertEquals(SignalArtworkStyle.IOS27, SignalArtworkStyle.fromStored(1))
        assertEquals(SignalArtworkStyle.CAPSULE, SignalArtworkStyle.fromStored(2))
        listOf(-1, 3, 99).forEach { assertEquals(SignalArtworkStyle.HYPEROS3, SignalArtworkStyle.fromStored(it)) }
    }


}
