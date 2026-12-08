package com.takekazex.hypertweak.ui.components.slider

import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

class SliderEditStateTest {
    @Test fun draggingOnlyPublishesFinalValueOnce() {
        val state = SliderEditState(10f)
        val writes = mutableListOf<Float>()
        for (value in 11..80) state.update(value.toFloat())
        assertEquals(80f, state.value, 0f)
        assertTrue(writes.isEmpty())
        state.finish()?.let(writes::add)
        state.finish()?.let(writes::add)
        assertEquals(listOf(80f), writes)
    }

    @Test fun integerNormalizationPrecedesEqualityAndUpdatesThumb() {
        val state = SliderEditState(10f)
        state.update(10.3f)
        assertNull(state.finish { it.roundToInt().toFloat() })
        assertEquals(10f, state.value, 0f)
        state.update(10.7f)
        assertEquals(11f, state.finish { it.roundToInt().toFloat() })
    }

}
