package com.takekazex.hypertweak.hook.rules.system

import com.takekazex.hypertweak.hook.base.dex.DexOperandIndex
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import java.io.File

class ForceGroupContractTest {
    @Test fun onlyRetireSummaryWhenAllChildrenCanLeave() {
        assertTrue(ForceGroupRecovery.canDetach(tracked = 3, active = 3, selected = 3, allUpdatesSelected = true))
        assertFalse(ForceGroupRecovery.canDetach(tracked = 3, active = 3, selected = 3, allUpdatesSelected = false))
        assertFalse(ForceGroupRecovery.canDetach(tracked = 2, active = 3, selected = 2, allUpdatesSelected = true))
        assertTrue(ForceGroupRecovery.canDetach(tracked = 3, active = 3, selected = 2, allUpdatesSelected = false))
    }

    @Test fun resolvesSynchronousSectionChangeOnDeviceJar() {
        val path = System.getenv("FORCE_GROUP_SERVICES")
        assumeNotNull(path)
        val target = ForceGroupContract.detach(DexOperandIndex(listOf(File(path!!))))
        assertEquals("maybeUngroupOnSectionChanged", target?.name)
    }

    @Test fun resolvesPublisherGuardOnDeviceJar() {
        val path = System.getenv("FORCE_GROUP_MIUI_SERVICES")
        assumeNotNull(path)
        assertNotNull(ForceGroupContract.resolve(DexOperandIndex(listOf(File(path!!)))))
    }
}
