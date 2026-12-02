package com.chaners.guiyuan.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CcTransitionClipPolicyTest {
    @Test
    fun missingNativeMobileTextHasNoGuessedSignalSlotEndpoint() {
        assertNull(
            CcTransitionClipPolicy.semanticFallbackBounds(
                preferredChildEntries = listOf("mobile_type_single", "mobile_type"),
                isRtl = false,
            ),
        )
        assertNull(
            CcTransitionClipPolicy.semanticFallbackBounds(
                preferredChildEntries = listOf("mobile_type"),
                isRtl = true,
            ),
        )

        val signal = CcTransitionClipPolicy.semanticFallbackBounds(
            preferredChildEntries = listOf("mobile_signal"),
            isRtl = false,
        )
        val rtlSignal = CcTransitionClipPolicy.semanticFallbackBounds(
            preferredChildEntries = listOf("mobile_signal"),
            isRtl = true,
        )
        requireNotNull(signal)
        requireNotNull(rtlSignal)
        assertEquals(0.48f, signal.left, 0.0001f)
        assertEquals(0.52f, rtlSignal.right, 0.0001f)
    }
}
