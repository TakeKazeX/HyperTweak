package com.takekazex.hypertweak.util.restart

import org.junit.Assert.assertEquals
import org.junit.Test

class RestartScopeOrderingTest {
    @Test
    fun `restart count is primary and automatic selection breaks ties`() {
        val packages = listOf(
            "com.example.low",
            "com.example.busy",
            "com.example.same-manual",
            "com.example.same-auto"
        )

        assertEquals(
            listOf(
                "com.example.busy",
                "com.example.same-auto",
                "com.example.same-manual",
                "com.example.low"
            ),
            smartRestartScopeOrder(
                packages = packages,
                restartCounts = mapOf(
                    "com.example.busy" to 8,
                    "com.example.same-manual" to 3,
                    "com.example.same-auto" to 3,
                    "com.example.low" to 1
                ),
                automaticallySelectedPackages = setOf("com.example.same-auto")
            )
        )
    }

}
