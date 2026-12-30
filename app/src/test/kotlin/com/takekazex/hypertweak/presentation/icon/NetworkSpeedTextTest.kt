package com.takekazex.hypertweak.presentation.icon

import com.takekazex.hypertweak.settings.contract.NetworkSpeedContent
import com.takekazex.hypertweak.settings.contract.NetworkSpeedLayout
import com.takekazex.hypertweak.settings.contract.NetworkSpeedOptions
import com.takekazex.hypertweak.settings.contract.NetworkSpeedPrecision
import com.takekazex.hypertweak.settings.contract.NetworkSpeedUnit
import org.junit.Assert.*
import org.junit.Test

class NetworkSpeedTextTest {
    @Test fun scalesLikeTheHostAndMarksOnlyAShownZeroIdle() {
        val native = NetworkSpeedOptions()
        fun shown(bytes: Long, options: NetworkSpeedOptions = native) =
            NetworkSpeedText.of(bytes, options).let { it.number + it.unit }
        assertEquals("1.50KB/s", shown(1536))
        assertEquals("999KB/s", shown(999 * 1024))
        assertEquals("0.98MB/s", shown(1000 * 1024))
        assertEquals("2K", shown(1536, native.copy(precision = NetworkSpeedPrecision.INTEGER, unit = NetworkSpeedUnit.PREFIX)))
        assertTrue(NetworkSpeedText.of(4, native).idle)
        assertFalse(NetworkSpeedText.of(100, native).idle)
        assertTrue(NetworkSpeedText.of(100, native.copy(precision = NetworkSpeedPrecision.INTEGER)).idle)
    }

    @Test fun slownessFollowsWhatIsShown() {
        val single = NetworkSpeedOptions(hideSlow = true, slowThresholdKb = 10)
        // Two rows show both directions whatever the stored content is.
        val dual = single.copy(layout = NetworkSpeedLayout.DUAL_ROW, content = NetworkSpeedContent.UPLOAD)
        val download = single.copy(content = NetworkSpeedContent.DOWNLOAD)
        val six = 6 * 1024L
        assertTrue(download.isSlow(100 * 1024L, six))
        assertFalse(download.isSlow(0, 10 * 1024L))
        assertTrue(dual.isSlow(six, six))
        assertFalse(dual.isSlow(0, 10 * 1024L))
        assertFalse(single.isSlow(six, six))
        assertFalse(NetworkSpeedOptions().isSlow(0, 0))
    }
}
