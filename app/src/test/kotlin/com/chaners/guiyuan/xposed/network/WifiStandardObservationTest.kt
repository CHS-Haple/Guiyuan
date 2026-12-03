package com.chaners.guiyuan.xposed.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiStandardObservationTest {
    @Test
    fun reloadTransfersRawOnlyForMatchingLiveFilteredStateAndPreservesNewReceipts() {
        val flow = Any()
        val old = WifiStandardObservation()
        old.bind(flow, 0)
        old.raw(flow, 5)
        assertNull(old.transferableRaw(Any()))
        val restored = WifiStandardObservation()
        restored.restoreRaw(flow, old.transferableRaw(flow), 0)
        assertEquals(WifiStandardState(system = 0, raw = 5), restored.seed(flow, 0, null))
        restored.raw(flow, 4)
        restored.restoreRaw(flow, 5, 0)
        assertEquals(WifiStandardState(system = 0, raw = 4), restored.seed(flow, 0, null))
        val changed = WifiStandardObservation()
        changed.restoreRaw(flow, 5, 6)
        assertEquals(WifiStandardState(system = 6), changed.seed(flow, 6, null))
        val early = WifiStandardObservation()
        early.raw(flow, 4)
        early.restoreRaw(flow, 5, 0)
        assertEquals(WifiStandardState(system = 0, raw = 4), early.seed(flow, 0, null))
    }

    @Test
    fun earlyProducerReceiptIsConsumedOnlyByItsOwnHomeFlow() {
        val flow = Any()
        val other = Any()
        val receipt = WifiStandardObservation()
        assertNull(receipt.raw(flow, 5))
        assertEquals(WifiStandardState(system = 0, raw = 5), receipt.bind(flow, 0))
        val unrelated = WifiStandardObservation()
        assertNull(unrelated.raw(flow, 6))
        assertEquals(WifiStandardState(system = 0), unrelated.bind(other, 0))
        val cleared = WifiStandardObservation()
        assertNull(cleared.raw(flow, 7))
        cleared.clearRaw()
        assertEquals(WifiStandardState(system = 0), cleared.bind(flow, 0))
    }

    @Test
    fun clearingHiddenStateDoesNotRetainOldRawOrFilteredDigit() {
        val flow = Any()
        val receipt = WifiStandardObservation()
        receipt.bind(flow, 0)
        receipt.raw(flow, 4)
        receipt.clearRaw()
        assertEquals(WifiStandardState(), receipt.seed(flow, null, null))
        assertEquals(WifiStandardState(system = 0), receipt.seed(flow, 0, null))
    }

    @Test
    fun nativeOwnerAndIndependentFilteredReceiptsAreRequired() {
        val receipt = WifiStandardObservation()
        val first = Any()
        val other = Any()
        assertEquals(WifiStandardState(system = 0), receipt.bind(first, 0))
        assertNull(receipt.raw(other, 7))
        assertEquals(WifiStandardState(system = 0, raw = 4), receipt.raw(first, 4))
        assertEquals(WifiStandardState(system = 0, raw = 5), receipt.raw(first, 5))
        assertNull(receipt.filtered(first, 0))
        assertEquals(WifiStandardState(system = 0, raw = 6), receipt.raw(first, 6))
        assertEquals(WifiStandardState(system = 6, raw = 6), receipt.filtered(first, 6))
        assertEquals(WifiStandardState(system = 7), receipt.bind(other, 7))
        assertNull(receipt.raw(first, 0))
        assertNull(receipt.bind(other, 7))
        assertEquals(WifiStandardState(), receipt.bind(null, null))
        assertNull(receipt.raw(other, 4))
    }
}
