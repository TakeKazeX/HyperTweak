package com.takekazex.hypertweak.settings.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

}
