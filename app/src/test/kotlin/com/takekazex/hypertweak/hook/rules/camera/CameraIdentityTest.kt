package com.takekazex.hypertweak.hook.rules.camera

import org.junit.Assert.assertTrue
import org.junit.Test

class CameraIdentityTest {

    // ── MasterLive (mode 231) carousel placement ─────────────────────────────────

    @Test
    fun `masterlive mode is fronted onto a K100-style array`() {
        // C1200 (K100) omits 231 entirely; the hook must prepend it, preserving the rest.
        val k100 = intArrayOf(167, 163, 254)
        val fronted = CameraIdentity.frontMasterLiveMode(k100)
        assertTrue(fronted!!.contentEquals(intArrayOf(231, 167, 163, 254)))
        // The input array must not be mutated in place.
        assertTrue(k100.contentEquals(intArrayOf(167, 163, 254)))
    }

    // ── MasterLive order-funnel correction (u2.P.y) ──────────────────────────────

    @Test
    fun `funnel inserts 231 before the more marker of a stale persisted order`() {
        // Shape of a persisted pref_camera_sort_modes_key captured before MasterLive existed.
        val stale = intArrayOf(167, 162, 163, 254, 232, 173)
        val fixed = CameraIdentity.placeMasterLiveModeBeforeMarker(stale)
        assertTrue(fixed!!.contentEquals(intArrayOf(167, 162, 163, 231, 254, 232, 173)))
        // The caller's array must not be mutated in place.
        assertTrue(stale.contentEquals(intArrayOf(167, 162, 163, 254, 232, 173)))
    }

    @Test
    fun `funnel moves 231 from behind the marker to the carousel side`() {
        // The static default list f62382k lists 231 AFTER the 254 marker (P.java index 12 vs 7).
        val defaultShaped = intArrayOf(167, 256, 186, 254, 232, 173, 231, 172)
        val fixed = CameraIdentity.placeMasterLiveModeBeforeMarker(defaultShaped)
        assertTrue(fixed!!.contentEquals(intArrayOf(167, 256, 186, 231, 254, 232, 173, 172)))
    }

    // ── MasterLive full focal line-up (v1()[231]) ────────────────────────────────

}
