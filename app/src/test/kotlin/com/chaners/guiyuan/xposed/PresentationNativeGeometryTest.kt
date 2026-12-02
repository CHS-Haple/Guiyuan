package com.chaners.guiyuan.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresentationNativeGeometryTest {
    private fun settled(
        nativeWidth: Int,
        laidOutWidth: Int = nativeWidth,
        attached: Boolean = true,
        layoutRequested: Boolean = false,
    ) = FakeCarrierNativeGeometryPolicy.isSettled(
        nativeMeasurementReady = FakeCarrierNativeGeometryPolicy.nativeMeasurementSettled(
            nativeWidthPx = nativeWidth,
            laidOutWidthPx = laidOutWidth,
            attached = attached,
            layoutRequested = layoutRequested,
        ),
        // The fixture keeps the verified native owner invariant;
        // tests of owner identity exercise the second stage explicitly.
        exclusiveParent = true,
        endAnchored = true,
    )

    @Test
    fun fakeWidthLeaseOnlyBorrowsVerifiedUnusedParentCapacity() {
        assertEquals(818, FakeCarrierNativeGeometryPolicy.leaseWidth(587, 818, true))
        assertNull(FakeCarrierNativeGeometryPolicy.leaseWidth(1361, 1309, true))
        assertNull(FakeCarrierNativeGeometryPolicy.leaseWidth(587, 587, true))
        assertNull(FakeCarrierNativeGeometryPolicy.leaseWidth(587, 818, false))
        assertNull(FakeCarrierNativeGeometryPolicy.leaseWidth(0, 818, true))
    }

    @Test
    fun nativeWidthChangeYieldsCurrentLeaseRatherThanFailingCcSession() {
        // Reproduced B1929: portrait 587 -> leased 819 -> native landscape 1357.
        assertFalse(FakeCarrierNativeGeometryPolicy.nativeReplacedLease(819, 819))
        assertTrue(FakeCarrierNativeGeometryPolicy.nativeReplacedLease(819, 1357))
        assertTrue(FakeCarrierNativeGeometryPolicy.nativeReplacedLease(819, 587))
        // A provisional zero is not permission to overwrite native layout.
        assertTrue(FakeCarrierNativeGeometryPolicy.nativeReplacedLease(819, 0))
    }

    @Test
    fun portraitNativeNarrowCarrierRemainsSystemUiOwned() {
        // Native ownership establishes the 587px baseline before any lease.
        assertTrue(settled(nativeWidth = 587))
    }

    @Test
    fun landscapeNativeOverhangRemainsSystemUiOwned() {
        // B1899: QS_FAKE 1361 end-anchored within a 1309-wide parent.
        assertTrue(settled(nativeWidth = 1361))
    }

    @Test
    fun nativeRotationReflowDefersCutoverWithoutClaimingForeignWidth() {
        // SystemUI rewrites LayoutParams before the corresponding View layout.
        assertFalse(settled(nativeWidth = 1361, laidOutWidth = 818, layoutRequested = true))
        assertFalse(settled(nativeWidth = 1361, laidOutWidth = 818))
        assertTrue(settled(nativeWidth = 1361))
        assertFalse(settled(nativeWidth = 587, laidOutWidth = 1361, layoutRequested = true))
        assertTrue(settled(nativeWidth = 587))
    }

    @Test
    fun nativeParentAndIconRowMustBothCompleteLayoutBeforeVisualCutover() {
        // B1900: after ignored slots are applied, the already-sized fake host
        // must not be mistaken for a fully measured icon row. A later native
        // onMeasure/onLayout and final pre-draw complete the cutover.
        assertTrue(settled(nativeWidth = 587))
        assertFalse(
            VisualMaskPolicy.shouldAdoptExistingNativeLayout(
                deferVisualMaskUntilLayout = true,
                laidOut = true,
                layoutRequested = true,
                width = 448,
                height = 108,
            ),
        )
        assertFalse(settled(nativeWidth = 587, layoutRequested = true))
        assertTrue(settled(nativeWidth = 587))
        assertTrue(
            VisualMaskPolicy.shouldAdoptExistingNativeLayout(
                deferVisualMaskUntilLayout = true,
                laidOut = true,
                layoutRequested = false,
                width = 448,
                height = 108,
            ),
        )
    }

    @Test
    fun unsupportedOrUnfinishedNativeHostIsNotAdopted() {
        assertFalse(settled(nativeWidth = 0))
        assertFalse(settled(nativeWidth = 587, attached = false))
        assertFalse(FakeCarrierNativeGeometryPolicy.isSettled(
            nativeMeasurementReady = true, exclusiveParent = false, endAnchored = true,
        ))
        assertFalse(FakeCarrierNativeGeometryPolicy.isSettled(
            nativeMeasurementReady = true, exclusiveParent = true, endAnchored = false,
        ))
    }
}
