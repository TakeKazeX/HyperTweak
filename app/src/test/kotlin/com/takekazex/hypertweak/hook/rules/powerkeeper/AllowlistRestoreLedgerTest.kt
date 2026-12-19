package com.takekazex.hypertweak.hook.rules.powerkeeper

import org.junit.Assert.assertEquals
import org.junit.Test

class AllowlistRestoreLedgerTest {
    private val ledger = AllowlistRestoreLedger()

    @Test fun userChoiceSurvivesRepeatedAddsUntilRestricted() {
        val batch = listOf("clock", "chosen", "cloud", "com.google.android.gms")
        ledger.recordRemoval("chosen")
        assertEquals(listOf("chosen", "com.google.android.gms"), ledger.filterAdds(batch, setOf("chosen"), true))
        assertEquals(listOf("chosen"), ledger.filterAdds(batch, setOf("chosen"), false))
        assertEquals(emptyList<String>(), ledger.filterAdds(batch, emptySet(), false))
    }

    @Test fun restoreSurvivesReloadAndIsConsumedEvenOnUnfilteredAdds() {
        ledger.recordRemoval("restored")
        val reloaded = AllowlistRestoreLedger().apply { restore(ledger.snapshot()) }
        val batch = listOf("blocked", "restored")
        assertEquals(listOf("restored"), reloaded.filterAdds(batch, emptySet(), false))
        assertEquals(emptyList<String>(), reloaded.filterAdds(batch, emptySet(), false))
        assertEquals(batch, ledger.filterAdds(batch, null, false))
        assertEquals(emptyList<String>(), ledger.filterAdds(batch, emptySet(), false))
    }
}
