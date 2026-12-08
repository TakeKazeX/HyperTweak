package com.takekazex.hypertweak.hook.rules.backgesture.hooks.systemui

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

class WallpaperCacheFileTest {
    @get:Rule val temporary = TemporaryFolder()
    private fun path() = File(temporary.root, "private-wallpaper/source.htwp")

    @Test fun replacementRuntimeReadsSavedPixelsOnlyForTheCurrentWallpaper() {
        val file = path()
        val pixels = "prepared-png".toByteArray()
        WallpaperCacheFile(file).write(41, pixels)
        val replacement = WallpaperCacheFile(file)
        assertArrayEquals(pixels, replacement.read(41))
        assertNull(replacement.read(42))
        assertNull(replacement.read(0))
    }

    @Test fun corruptPixelsAndTruncatedRecordsAreMisses() {
        val file = path()
        val disk = WallpaperCacheFile(file)
        disk.write(41, byteArrayOf(1, 2, 3))
        RandomAccessFile(file, "rw").use { it.seek(it.length() - 1); it.writeByte(99) }
        assertNull(disk.read(41))
        disk.write(41, byteArrayOf(1, 2, 3))
        RandomAccessFile(file, "rw").use { it.setLength(it.length() - 1) }
        assertNull(disk.read(41))
    }

}
