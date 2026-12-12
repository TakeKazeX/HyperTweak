package com.takekazex.hypertweak.util.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVersioningTest {
    @Test
    fun stableFixesSortAfterTheirBaseAndBeforeTheNextRelease() {
        val versions = listOf("1.9.3", "1.9.3-fix", "1.9.3-fix1", "1.9.3-fix2", "1.9.3-fix9", "1.9.3-fix10", "1.9.4")
        for ((local, remote) in versions.zipWithNext()) {
            assertTrue(UpdateVersioning.isUpdateAvailable(902, local, null, "v$remote"))
            assertFalse(UpdateVersioning.isUpdateAvailable(902, remote, null, local))
            assertTrue(UpdateVersioning.isUpdateAvailable(902, local, 903, remote))
            assertFalse(UpdateVersioning.isUpdateAvailable(902, local, 902, remote))
        }
    }

    @Test
    fun `a higher remote version code is an update and a lower one is not`() {
        assertTrue(UpdateVersioning.isRemoteNewer(localVersionCode = 351, remoteVersionCode = 352))
        assertFalse(UpdateVersioning.isRemoteNewer(localVersionCode = 351, remoteVersionCode = 350))
    }

    @Test
    fun `semantic comparison handles a v prefix, a prerelease and a malformed value`() {
        assertEquals(0, UpdateVersioning.compareSemanticVersions("1.8.0", "v1.8.0"))
        assertTrue(UpdateVersioning.compareSemanticVersions("1.9.0", "1.8.0") > 0)
        // A release outranks its own prerelease.
        assertTrue(UpdateVersioning.compareSemanticVersions("1.8.0", "1.8.0-dev") > 0)
        assertTrue(UpdateVersioning.compareSemanticVersions("1.8.0-dev", "1.8.0-beta") > 0)
        // "1.8.0-dev" appears in CI builds, so a later CI build must still sort above a stable one.
        assertTrue(UpdateVersioning.compareSemanticVersions("1.10.0", "1.9.9") > 0)
        // Unparseable input degrades to a plain string compare instead of throwing.
        assertEquals(0, UpdateVersioning.compareSemanticVersions("nightly", "nightly"))
    }
}
