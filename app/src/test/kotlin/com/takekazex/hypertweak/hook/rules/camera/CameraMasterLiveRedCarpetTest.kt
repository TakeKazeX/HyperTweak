package com.takekazex.hypertweak.hook.rules.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraMasterLiveRedCarpetTest {
    @Test
    fun `red carpet type inserted right after ultra pixel`() {
        val order = CameraMasterLiveRedCarpet.orderedKeys(listOf("0", "2", "3"))
        assertEquals(listOf("0", "1", "2", "3"), order)
    }

    @Test
    fun `misplaced red carpet entry is re-positioned`() {
        val order = CameraMasterLiveRedCarpet.orderedKeys(listOf("0", "2", "1", "3"))
        assertEquals(listOf("0", "1", "2", "3"), order)
    }

}
