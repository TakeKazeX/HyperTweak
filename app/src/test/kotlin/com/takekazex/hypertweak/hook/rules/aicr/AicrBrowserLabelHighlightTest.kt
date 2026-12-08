package com.takekazex.hypertweak.hook.rules.aicr

import com.takekazex.hypertweak.hook.rules.aicr.AicrBrowserCardText.Range
import org.junit.Assert.*
import org.junit.Test

class AicrBrowserLabelHighlightTest {
    @Test
    fun nativeApplicationRangeAdaptsToAnyInstalledBrowserLabel() {
        for (label in listOf("Microsoft Edge", "Via", "Firefox", "Chrome", "浏览器", "自定义🌏浏览器名称")) {
            // The host's vendor label need not equal the localized PackageManager label.
            val result = AicrBrowserCardText.rewrite("在小米浏览器中打开", listOf(Range(1, 6)), "浏览器", label)!!
            assertEquals("在${label}中打开", result.text)
            assertEquals(listOf(Range(1, 1 + label.length)), result.highlights)
            val repeated = AicrBrowserCardText.rewrite(result.text, result.highlights, label, label)!!
            assertEquals(result, repeated)
        }
    }

    @Test
    fun utf16OffsetsPreserveSupplementaryCharacters() {
        val result = AicrBrowserCardText.rewrite("🌏在旧浏览器中打开", listOf(Range(3, 7)), "旧浏览器", "🦊 Firefox")!!
        assertEquals("🌏在🦊 Firefox中打开", result.text)
        assertEquals("🦊 Firefox", result.text.substring(result.highlights[0].start, result.highlights[0].end))
    }

}
