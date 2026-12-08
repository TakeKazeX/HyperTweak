package com.takekazex.hypertweak.settings.contract

import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsGroups
import com.takekazex.hypertweak.hook.runtime.settings.RuntimeSettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomCornerActionsTest {
    @Test fun parsesAllBuiltInAndAssistantSpecs() {
        val builtIns = listOf(
            BottomCornerAction.FollowSystem,
            BottomCornerAction.Off,
            BottomCornerAction.DefaultAssistant,
            BottomCornerAction.GoogleLens,
            BottomCornerAction.CircleToSearch,
            BottomCornerAction.Flashlight,
            BottomCornerAction.ForceStop,
            BottomCornerAction.Screenshot,
            BottomCornerAction.PreviousApp,
            BottomCornerAction.LockScreen,
            BottomCornerAction.ExpandNotifications,
            BottomCornerAction.ExpandControlCenter,
        )
        for (action in builtIns) {
            assertEquals(action, BottomCornerActions.parse(action.spec))
            assertTrue(BottomCornerActions.validSpec(action.spec))
        }
        val assistant = BottomCornerAction.Assistant("com.openai.chatgpt")
        assertEquals(assistant, BottomCornerActions.parse("assistant:com.openai.chatgpt"))
        assertTrue(BottomCornerActions.validSpec("assistant:com.openai.chatgpt"))
        assertTrue(BottomCornerActions.validSpec(""))
    }

    @Test fun rejectsMalformedSpecs() {
        val invalid = listOf(
            "unknown_action",
            "assistant:",
            "assistant:nodot",
            "assistant:.leading.dot",
            "assistant:trailing.dot.",
            "assistant:com.bad..pkg",
            "assistant:com.bad/pkg",
            "assistant:com.bad pkg",
            "assistant:" + "a.".repeat(130) + "b",
        )
        for (spec in invalid) {
            assertNull("expected null for $spec", BottomCornerActions.parse(spec))
            assertFalse("expected invalid for $spec", BottomCornerActions.validSpec(spec))
        }
    }

    @Test fun legacyUpgradeFallsBackToPackedSlotsWhenSpecsAreEmpty() {
        val packed = BottomCornerActions.withAction(
            BottomCornerActions.withAction(0, false, BottomCornerActions.GOOGLE_LENS),
            true,
            BottomCornerActions.DEFAULT_ASSISTANT,
        )
        assertEquals(BottomCornerAction.GoogleLens, BottomCornerActions.resolve(packed, "", "", false))
        assertEquals(BottomCornerAction.DefaultAssistant, BottomCornerActions.resolve(packed, "", "", true))
        assertTrue(BottomCornerActions.uses(packed, "", "", BottomCornerAction.GoogleLens))
        assertTrue(BottomCornerActions.uses(packed, "", "", BottomCornerAction.DefaultAssistant))
        assertFalse(BottomCornerActions.uses(packed, "", "", BottomCornerAction.CircleToSearch))
    }

    @Test fun customActionSharingNativeGateDoesNotTriggerDefaultAssistant() {
        val packed = BottomCornerActions.withAction(0, false, BottomCornerAction.Flashlight.nativeSlot)
        assertEquals(BottomCornerActions.CUSTOM_GATE, BottomCornerActions.action(packed, false))
        assertEquals(
            BottomCornerAction.Flashlight,
            BottomCornerActions.resolve(packed, BottomCornerAction.Flashlight.spec, "", false),
        )
        assertFalse(
            BottomCornerActions.uses(
                packed,
                BottomCornerAction.Flashlight.spec,
                "",
                BottomCornerAction.DefaultAssistant,
            ),
        )
    }

    @Test fun extendedCornerSpecsValidateAndRouteToSystemUiAndSystemServer() {
        val values = mapOf(
            PlatformSettingsKeys.KEY_BOTTOM_CORNER_LEFT_ACTION to BottomCornerAction.Flashlight.spec,
            PlatformSettingsKeys.KEY_BOTTOM_CORNER_RIGHT_ACTION to BottomCornerAction.Assistant("com.anthropic.claude").spec,
        )
        assertNotNull(RuntimeSettingsSnapshot.read(1L, values))
        assertNull(
            RuntimeSettingsSnapshot.read(
                1L,
                mapOf(PlatformSettingsKeys.KEY_BOTTOM_CORNER_LEFT_ACTION to "assistant:invalid/pkg"),
            ),
        )
        for (process in listOf("system_server", "com.android.systemui", "com.google.android.googlequicksearchbox")) {
            val target = RuntimeSettingsGroups.target(process)
            assertEquals(values, RuntimeSettingsGroups.subset(target, values))
        }
    }
}
