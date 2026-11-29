package com.takekazex.hypertweak.util.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceHardwareInfoTest {
    @Test fun `file system uses exact or nearest parent mount not a path prefix`() {
        val mounts = listOf(
            "/dev/root / erofs ro 0 0",
            "tmpfs /data_mirror tmpfs rw 0 0",
            "/dev/block/dm-8 /data f2fs rw 0 0",
            "invalid",
            "/dev/block/dm-9 /data/media ext4 rw 0 0"
        )
        assertEquals("f2fs", DeviceHardwareInfo.fileSystem(mounts.asSequence(), "/data"))
        assertEquals("ext4", DeviceHardwareInfo.fileSystem(mounts.asSequence(), "/data/media/0"))
        assertEquals("erofs", DeviceHardwareInfo.fileSystem(mounts.asSequence(), "/database"))
        assertNull(DeviceHardwareInfo.fileSystem(sequenceOf("invalid"), "/data"))
    }

    @Test fun `cpu clusters name contiguous and sparse cores with frequency and governor`() {
        assertEquals("CPU0–5 · 0.38–3.63 GHz · walt", DeviceHardwareInfo.cpuCluster("0 1 2 3 4 5\n", 384000, 3628800, "walt"))
        assertEquals("CPU7 · 4.61 GHz", DeviceHardwareInfo.cpuCluster("7", null, 4608000, null))
        assertEquals("CPU0,CPU2", DeviceHardwareInfo.cpuCluster("2 0", 0, 0, " "))
        assertNull(DeviceHardwareInfo.cpuCluster("", 1, 2, "walt"))
    }

    @Test fun `vulkan version unpacks the api version and rejects zero`() {
        assertEquals("1.4.303", DeviceHardwareInfo.vulkanVersion((1 shl 22) or (4 shl 12) or 303))
        assertNull(DeviceHardwareInfo.vulkanVersion(0))
    }

    @Test fun `meminfo keeps kilobyte values and skips malformed lines`() {
        val values = DeviceHardwareInfo.memInfo(sequenceOf("SwapTotal:  16777212 kB", "SwapFree: 10056552 kB", "broken", "Odd: x kB"))
        assertEquals(mapOf("SwapTotal" to 16777212L, "SwapFree" to 10056552L), values)
    }
}
