package com.takekazex.hypertweak.hook.rules.freeform

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FreeformLaunchPolicyTest {
    @Test fun matchesShareTargetsAndOnlyTheWeChatCallback() {
        assertEquals(FreeformLaunchScenario.SHARE, freeformLaunchScenario("sender.app", "target.app", "target.Share", Intent.ACTION_SEND, null))
        assertEquals(FreeformLaunchScenario.SHARE, freeformLaunchScenario("sender.app", "target.app", "target.Share", Intent.ACTION_SEND_MULTIPLE, null))
        assertEquals(FreeformLaunchScenario.SHARE, freeformLaunchScenario(
            "sender.app", "com.tencent.mm", "com.tencent.mm.plugin.base.stub.WXEntryActivity", null, null,
        ))
        assertNull(freeformLaunchScenario("sender.app", "com.tencent.mm", "com.tencent.mm.Launcher", null, null))
    }

    @Test fun copyDirectRequiresTheAicrCallerAndClipboardWebAction() {
        fun scenario(caller: String, marker: String?, scheme: String = "https") =
            freeformLaunchScenario(caller, "browser.app", "browser.Open", Intent.ACTION_VIEW, scheme, marker)

        assertEquals(FreeformLaunchScenario.COPY_DIRECT_LINK, scenario("com.xiaomi.aicr", "clipboard_open"))
        assertNull(scenario("com.xiaomi.aicr", null))
        assertNull(scenario("com.xiaomi.aicr", "clipboard_open", "tel"))
        assertNull(scenario("sender.app", "clipboard_open"))
    }

}
