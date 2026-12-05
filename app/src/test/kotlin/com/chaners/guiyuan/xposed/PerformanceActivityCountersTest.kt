package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceActivityCountersTest {
    private val token = "123e4567-e89b-42d3-a456-426614174000"

    @After
    fun reset() {
        PerformanceActivityCounters.retire()
    }

    @Test
    fun recordsOnlyInsideExplicitSession() {
        PerformanceActivityCounters.measureModel { Unit }
        PerformanceActivityCounters.redrawRequested()
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        repeat(4) { PerformanceActivityCounters.measureModel { Unit } }
        repeat(2) { PerformanceActivityCounters.modelChanged() }
        repeat(3) { PerformanceActivityCounters.redrawRequested() }
        PerformanceActivityCounters.measureDraw { Unit }
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        assertEquals(1200L, result.observedFromElapsedMs)
        assertEquals(31000L, result.observedUntilElapsedMs)
        assertEquals(4L, result.modelEvaluations)
        assertEquals(2L, result.modelChanges)
        assertEquals(3L, result.redrawRequests)
        assertEquals(1L, result.completedDraws)
        assertEquals(4L, result.modelTiming?.samples)
        assertEquals(1L, result.drawTiming?.samples)
        PerformanceActivityCounters.measureModel { Unit }
        assertNull(PerformanceActivityCounters.finish(token, 32000L))
    }

    @Test
    fun mismatchedTokenCannotCloseCurrentSession() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1500L)
        PerformanceActivityCounters.measureModel { Unit }
        assertNull(PerformanceActivityCounters.finish("other", 31000L))
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        assertEquals(1L, result.modelEvaluations)
    }

    @Test
    fun wakingLateAfterSleepDiscardsExpiredCounters() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerformanceActivityCounters.measureModel { Unit }
        assertNull(PerformanceActivityCounters.finish(token, 34_000L))
        assertNull(PerformanceActivityCounters.finish(token, 34_100L))
    }

    @Test
    fun generationRetirementDiscardsCountersWithoutPublishing() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1500L)
        PerformanceActivityCounters.measureModel { Unit }
        PerformanceActivityCounters.retire()
        assertNull(PerformanceActivityCounters.finish(token, 31000L))
    }

    @Test
    fun visibilityPairsIgnoreDuplicateAndUnmatchedCallbacks() {
        PerformanceActivityCounters.ccVisibilityReceived(true)
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        listOf(false, false, true, true, false, false, true).forEach(PerformanceActivityCounters::ccVisibilityReceived)
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        assertEquals(7L, result.ccVisibility?.receipts)
        assertEquals(1L, result.ccVisibility?.visibleHiddenPairs)
    }

    @Test
    fun noVisibilityCallbackIsUnavailableNotZeroPairs() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        assertNull(requireNotNull(PerformanceActivityCounters.finish(token, 31000L)).ccVisibility)
    }

    @Test
    fun visibilityEvidenceDoesNotLeakAcrossSessions() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerformanceActivityCounters.ccVisibilityReceived(true)
        PerformanceActivityCounters.retire()
        PerformanceActivityCounters.begin(ActivityRequest(token, 32000L, 62000L), 32100L)
        PerformanceActivityCounters.ccVisibilityReceived(false)
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 62000L))
        assertEquals(1L, result.ccVisibility?.receipts)
        assertEquals(0L, result.ccVisibility?.visibleHiddenPairs)
    }

    @Test
    fun completionGraceDoesNotAcceptAnExpiredStart() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 31000L)
        PerformanceActivityCounters.measureModel { Unit }
        assertNull(PerformanceActivityCounters.finish(token, 32000L))
    }
}
