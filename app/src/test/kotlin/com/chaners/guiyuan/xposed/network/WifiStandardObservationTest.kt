package com.chaners.guiyuan.xposed.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiStandardObservationTest {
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
