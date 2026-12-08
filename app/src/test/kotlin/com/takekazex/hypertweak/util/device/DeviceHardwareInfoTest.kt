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

}
