package com.takekazex.hypertweak.hook.rules.quicksearchbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class QsbExtraEnginesTest {
    private fun merge(host: List<String>, count: Int) = QsbExtraEngines.merge(host, count, { it }, { it.name })

    @Test fun addedEnginesFollowTheVisibleHostEngines() {
        val (list, visible) = merge(listOf("baidu", "douyin", "360", "hidden"), 3)
        val added = QsbExtraEngines.all.map { it.name }
        assertEquals(listOf("baidu", "douyin", "360") + added + "hidden", list)
        // The host truncates the search-box list to the visible count: the hidden engine stays hidden.
        assertEquals(3 + added.size, visible)
    }

    @Test fun engineTheHostAlreadyListsIsNotDuplicated() {
        val (list, visible) = merge(listOf("baidu", "sogou"), 5)
        assertEquals(1, list.count { it == "sogou" })
        assertEquals(list.size, visible)
    }

    @Test fun catalogIsUsableByTheHost() {
        val reserved = setOf("baidu", "onesearch", "aisearch", "douyin", "360")
        assertEquals(QsbExtraEngines.all.size, QsbExtraEngines.all.map { it.name }.toSet().size)
        QsbExtraEngines.all.forEach { engine ->
            assertTrue(engine.name, engine.name.isNotBlank() && engine.name !in reserved)
            assertTrue(engine.name, engine.template.startsWith("https://") && QsbExtraEngines.TERMS in engine.template)
            engine.icon?.let { icon ->
                val png = Base64.getDecoder().decode(icon.substringAfter("data:image/png;base64,"))
                assertTrue(engine.name, icon.startsWith("data:image/png;base64,") && png.copyOfRange(1, 4).decodeToString() == "PNG")
            }
        }
    }
}
