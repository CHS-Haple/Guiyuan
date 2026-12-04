package com.chaners.guiyuan.xposed.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The authoritative tint's alpha gates fallback; no synthetic colour is introduced. */
class StatusIconTintPriorityBoundaryTest {
    @Test
    fun invisibleLocationAndPeerCannotOverrideNativeManagerFallback() {
        assertEquals(
            0xff334455.toInt(),
            StatusIconTintPolicy.statusIconTint(
                locationAwareTint = 0x00112233,
                peerAppliedTint = 0x00010203,
                managerFallbackTint = 0xff334455.toInt(),
                fallbackTint = 0xff778899.toInt(),
            ),
        )
    }

    @Test
    fun opaqueNativeBlackRemainsAValidTintAuthority() {
        assertEquals(
            0xff000000.toInt(),
            StatusIconTintPolicy.statusIconTint(
                locationAwareTint = 0xff000000.toInt(),
                peerAppliedTint = 0xffffffff.toInt(),
                managerFallbackTint = null,
                fallbackTint = null,
            ),
        )
    }

    @Test
    fun finalFallbackOnlyAppliesIfAllNativeWitnessesAreUnavailable() {
        assertEquals(
            0x80334455.toInt(),
            StatusIconTintPolicy.statusIconTint(
                locationAwareTint = null,
                peerAppliedTint = 0x00123456,
                managerFallbackTint = 0x00000000,
                fallbackTint = 0x80334455.toInt(),
            ),
        )
    }

    @Test
    fun missingOrFullyTransparentTintInputsReturnNoInventedColor() {
        assertNull(StatusIconTintPolicy.statusIconTint(null, null, null, null))
        assertNull(StatusIconTintPolicy.statusIconTint(0x00ffffff, 0x00112233, 0, 0x00334455))
    }
}
