package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.xposed.CcHomeHandoffPolicy.ZeroBoundary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CcHomeHandoffPolicyTest {
    private fun yieldToCc(
        visible: Boolean,
        fraction: Float,
        awaitingNativeCommit: Boolean = false,
    ) = CcHomeHandoffPolicy.yieldToNativePanel(
        nativePanelVisible = visible,
        nativeExpansion = fraction,
        zeroBoundary = if (awaitingNativeCommit) ZeroBoundary.AWAITING_NATIVE else ZeroBoundary.NONE,
    )

    @Test
    fun slowCloseReturnsHomeAfterNativeZeroCallbackBodyNotBefore() {
        assertTrue(yieldToCc(visible = true, fraction = 0.65f))
        assertTrue(yieldToCc(visible = true, fraction = 0.12f))
        // The intercepted callback runs before native proceed, so this
        // synchronous edge still belongs to the native CC scene.
        assertTrue(yieldToCc(
            visible = true, fraction = 0f, awaitingNativeCommit = true,
        ))
        // After native proceed, zero is the exact settled Home handoff.
        assertFalse(yieldToCc(visible = true, fraction = 0f))
        assertFalse(yieldToCc(
            visible = false, fraction = 0f, awaitingNativeCommit = true,
        ))
    }

    @Test
    fun repeatedZeroDoesNotRevokeAnAlreadyCommittedHomeOwner() {
        assertEquals(ZeroBoundary.AWAITING_NATIVE, CcHomeHandoffPolicy.zeroBoundary(
            previous = ZeroBoundary.NONE,
            nativePanelVisible = true,
            previousFraction = 0.12f,
            currentFraction = 0f,
            ccOwnedBeforeCallback = true,
        ))
        assertEquals(ZeroBoundary.RETURNED, CcHomeHandoffPolicy.zeroBoundary(
            previous = ZeroBoundary.RETURNED,
            nativePanelVisible = true,
            previousFraction = 0f,
            currentFraction = 0f,
            ccOwnedBeforeCallback = false,
        ))
        assertEquals(ZeroBoundary.NONE, CcHomeHandoffPolicy.zeroBoundary(
            previous = ZeroBoundary.AWAITING_NATIVE,
            nativePanelVisible = false,
            previousFraction = 0.12f,
            currentFraction = 0f,
            ccOwnedBeforeCallback = true,
        ))
    }

    @Test
    fun delayedReadyCallbackCannotHideHomeAfterSlowClose() {
        assertFalse(yieldToCc(visible = true, fraction = 0f))
        assertFalse(yieldToCc(visible = true, fraction = 0f))
    }

    @Test
    fun partialPullRetainsNativeCcOwnershipAfterProjectionFailure() {
        assertTrue(yieldToCc(visible = true, fraction = 0.4f))
        assertTrue(yieldToCc(visible = true, fraction = 0.9114128f))
        assertFalse(yieldToCc(visible = true, fraction = 0f))
    }

    @Test
    fun fastCloseAndReopenFollowLatestNativeSignals() {
        assertFalse(yieldToCc(visible = false, fraction = 0.7f))
        assertFalse(yieldToCc(visible = true, fraction = 0f))
        assertTrue(yieldToCc(visible = true, fraction = 0.05f))
    }

    @Test
    fun openingArmsFakeBeforeHomeLosesOpacity() {
        // On a new native visible edge, Home may still hold a recorded visible frame.
        // Waiting for its separate root's pre-draw to hide Home leaves FAKE unarmed.
        assertFalse(yieldToCc(visible = true, fraction = 0f))
        assertTrue(CcHomeHandoffPolicy.keepFakeVisual(true, ZeroBoundary.NONE) { true })
        assertEquals(ZeroBoundary.NONE, CcHomeHandoffPolicy.zeroBoundary(
            previous = ZeroBoundary.NONE,
            nativePanelVisible = true,
            previousFraction = 0f,
            currentFraction = 0f,
            ccOwnedBeforeCallback = false,
        ))
        assertTrue(CcHomeHandoffPolicy.keepFakeVisual(true, ZeroBoundary.NONE) { false })
    }

    @Test
    fun returnedHomeRetiresFakeAndNativeReversalRearmsIt() {
        assertTrue(CcHomeHandoffPolicy.keepFakeVisual(true, ZeroBoundary.AWAITING_NATIVE) { true })
        assertTrue(CcHomeHandoffPolicy.keepFakeVisual(true, ZeroBoundary.RETURNED) { false })
        assertFalse(CcHomeHandoffPolicy.keepFakeVisual(true, ZeroBoundary.RETURNED) { true })
        val reopened = CcHomeHandoffPolicy.zeroBoundary(
            previous = ZeroBoundary.RETURNED,
            nativePanelVisible = true,
            previousFraction = 0f,
            currentFraction = 0.001f,
            ccOwnedBeforeCallback = false,
        )
        assertEquals(ZeroBoundary.NONE, reopened)
        assertTrue(CcHomeHandoffPolicy.keepFakeVisual(true, reopened) { true })
        assertFalse(CcHomeHandoffPolicy.keepFakeVisual(false, reopened) { false })
    }

    @Test
    fun invalidNativeFractionDoesNotStealHomeOwnership() {
        assertFalse(yieldToCc(visible = true, fraction = Float.NaN))
        assertFalse(yieldToCc(visible = true, fraction = Float.POSITIVE_INFINITY))
    }
}
