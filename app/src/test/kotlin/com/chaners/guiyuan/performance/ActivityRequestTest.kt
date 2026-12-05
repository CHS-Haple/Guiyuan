package com.chaners.guiyuan.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityRequestTest {
    private val token = "123e4567-e89b-42d3-a456-426614174000"

    @Test
    fun parsesBoundedValidRequest() {
        val lease = ActivityRequest(token, 10_000L, 40_000L)
        assertEquals(lease, ActivityRequest.decode(lease.encode(), 10_200L))
        assertTrue(lease.isValid(10_200L))
        assertFalse(lease.isValid(40_000L))
    }

    @Test
    fun requestCannotReplayAcrossRuntimeGenerations() {
        val issued = ActivityRequest(token, 10_000L, 40_000L)
        assertTrue(issued.belongsToGeneration(9_999L))
        assertTrue(issued.belongsToGeneration(10_000L))
        assertFalse(issued.belongsToGeneration(10_001L))
        assertFalse(issued.belongsToGeneration(-1L))
    }

    @Test
    fun expiryCallbackCannotReportEarlyOrAfterElapsedClockSleep() {
        val request = ActivityRequest(token, 10_000L, 40_000L)
        assertFalse(request.isTimelyCompletion(39_999L))
        assertTrue(request.isTimelyCompletion(40_000L))
        assertTrue(request.isTimelyCompletion(42_000L))
        assertFalse(request.isTimelyCompletion(42_001L))
    }

    @Test
    fun rejectsExpiredFutureOversizedAndMalformedRequests() {
        assertNull(ActivityRequest.decode(null, 15_000L))
        assertNull(ActivityRequest.decode("1|" + token + "|x|40000", 15_000L))
        assertNull(ActivityRequest.decode("1|" + token + "|10000|200000", 15_000L))
        assertNull(ActivityRequest.decode("1|" + token + "|10000|40000", 40_000L))
        assertNull(ActivityRequest.decode("1|" + token + "|50000|60000", 15_000L))
        assertNull(ActivityRequest.decode("1|" + token + "|10000|40000|extra", 15_000L))
        assertNull(ActivityRequest.decode("1|" + "x".repeat(150) + "|10000|40000", 15_000L))
        assertNull(ActivityRequest.decode("1|not-a-random-token|10000|40000", 15_000L))
    }

    @Test
    fun doesNotTreatInvalidTransportTokenAsValid() {
        val raw = ActivityRequest("123e4567-e89b-12d3-a456-426614174000", 10_000L, 40_000L)
        assertFalse(raw.isValid(15_000L))
    }

    @Test
    fun completionGraceNeverAuthorizesLateObservationStart() {
        val request = ActivityRequest(token, 10_000L, 40_000L)
        assertTrue(request.acceptsObservation(10_000L, 40_000L))
        assertTrue(request.acceptsObservation(39_999L, 42_000L))
        assertFalse(request.acceptsObservation(9_999L, 40_000L))
        assertFalse(request.acceptsObservation(40_000L, 40_001L))
        assertFalse(request.acceptsObservation(40_001L, 42_000L))
        assertFalse(request.acceptsObservation(10_000L, 42_001L))
        assertFalse(request.acceptsObservation(39_999L, 39_999L))
    }
}
