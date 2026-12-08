package com.takekazex.hypertweak.hook.rules.system

import com.takekazex.hypertweak.settings.contract.VolumeKeyStepPolicy
import org.junit.Assert.*
import org.junit.Test

class VolumeKeyStepPolicyTest {
    private fun next(current: Int, direction: Int, steps: Int = 20, min: Int = 0, max: Int = 150) =
        VolumeKeyStepPolicy.nextIndex(current, min, max, steps, direction)
    private fun percent(index: Int) = kotlin.math.round(index * 100f / 150).toInt()

    @Test fun twentyStepsAddFivePercentFromDraggedSeventeenPercentWithoutSnapping() {
        // Public index 26 reads as 17%; it must go to 12/22%, never a multiple-of-five grid.
        assertEquals(12, percent(next(26, -1)))
        assertEquals(22, percent(next(26, 1)))
        assertEquals(18, next(26, -1))
        assertEquals(33, next(26, 1))
    }

    @Test fun repeatedReversalsKeepTheCurrentPercentageOffset() {
        var current = 26
        repeat(200) {
            current = next(current, 1)
            assertEquals(22, percent(current))
            current = next(current, -1)
            assertEquals(17, percent(current))
        }
    }

}
