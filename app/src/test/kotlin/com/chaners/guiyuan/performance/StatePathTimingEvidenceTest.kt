package com.chaners.guiyuan.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatePathTimingEvidenceTest {
    private val receipts = StateReceiptEvidence(StateReceiptCount(2, 1), StateReceiptCount(0, 0), StateReceiptCount(0, 0))
    private val one = StatePathTiming(ActivityPathTiming(1, 4_000_000, 4_000_000, listOf(0L, 0L, 1L, 0L)), 1_000, 2)
    private val empty = StatePathTiming(ActivityPathTiming(0, 0, 0, listOf(0L, 0L, 0L, 0L)), null, null)
    private val evidence = StatePathTimingEvidence(listOf(one, one, empty, empty, empty, empty))

    @Test
    fun optionalWireRequiresMatchingReceiptsAndValidPeakEvidence() {
        val wire = requireNotNull(evidence.encode(receipts))
        assertEquals(evidence, StatePathTimingEvidence.decode(wire, receipts))
        assertNull(StatePathTimingEvidence.decode(wire, null))
        assertNull(StatePathTimingEvidence.decode(wire, receipts.copy(battery = StateReceiptCount(1, 1))))
        assertNull(StatePathTimingEvidence.decode(wire + ",0", receipts))
        assertNull(StatePathTimingEvidence.decode(wire.replaceFirst("1000,2", "-1,2"), receipts))
        assertNull(evidence.copy(paths = listOf(one.copy(peakJavaThreadId = null), one, empty, empty, empty, empty)).encode(receipts))
    }

    @Test
    fun longManualWindowUsesActualEndpointRatherThanFixedLeaseDuration() {
        val longEvidence = evidence.copy(paths = listOf(one.copy(peakStartOffsetNs = 120_000_000_000L), one, empty, empty, empty, empty))
        val wire = requireNotNull(longEvidence.encode(receipts, 125_000L))
        assertEquals(longEvidence, StatePathTimingEvidence.decode(wire, receipts, 125_000L))
        assertNull(StatePathTimingEvidence.decode(wire, receipts, 100_000L))
        assertNull(StatePathTimingEvidence.decode(wire, receipts, Long.MAX_VALUE))
    }
}
