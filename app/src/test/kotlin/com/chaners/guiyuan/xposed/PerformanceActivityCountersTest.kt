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
        PerformanceActivityCounters.modelEvaluated()
        PerformanceActivityCounters.redrawRequested()
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        repeat(4) { PerformanceActivityCounters.modelEvaluated() }
        repeat(2) { PerformanceActivityCounters.modelChanged() }
        repeat(3) { PerformanceActivityCounters.redrawRequested() }
        PerformanceActivityCounters.completedDraw()
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        assertEquals(1200L, result.observedFromElapsedMs)
        assertEquals(31000L, result.observedUntilElapsedMs)
        assertEquals(4L, result.modelEvaluations)
        assertEquals(2L, result.modelChanges)
        assertEquals(3L, result.redrawRequests)
        assertEquals(1L, result.completedDraws)
        PerformanceActivityCounters.modelEvaluated()
        assertNull(PerformanceActivityCounters.finish(token, 32000L))
    }

    @Test
    fun mismatchedTokenCannotCloseCurrentSession() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1500L)
        PerformanceActivityCounters.modelEvaluated()
        assertNull(PerformanceActivityCounters.finish("other", 31000L))
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31000L))
        assertEquals(1L, result.modelEvaluations)
    }

    @Test
    fun wakingLateAfterSleepDiscardsExpiredCounters() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1200L)
        PerformanceActivityCounters.modelEvaluated()
        assertNull(PerformanceActivityCounters.finish(token, 34_000L))
        assertNull(PerformanceActivityCounters.finish(token, 34_100L))
    }

    @Test
    fun generationRetirementDiscardsCountersWithoutPublishing() {
        PerformanceActivityCounters.begin(ActivityRequest(token, 1000L, 31000L), 1500L)
        PerformanceActivityCounters.modelEvaluated()
        PerformanceActivityCounters.retire()
        assertNull(PerformanceActivityCounters.finish(token, 31000L))
    }
}
