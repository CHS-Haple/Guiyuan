package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceProgressTest {
    private val plan = planPerformance(PerformanceScenario.IDLE_APP, 120_000L)
    private val start = 100_000L

    @Test
    fun preparationContributesToOverallProgress() {
        val timing = PerformancePhaseTiming(1, PerformanceTimedPhase.PREPARATION, start, 10)
        val result = performanceProgress(PerformanceState.Preparing(plan), 1, timing, start + 5_000L)
        assertEquals(5f / 210f, result.fraction, 0.00001f)
        assertEquals(205, result.remainingSeconds)
        assertEquals(5, result.phaseRemainingSeconds)
    }

    @Test
    fun samplerDoesNotAdvanceUntilFirstReadCompletes() {
        val result = performanceProgress(PerformanceState.Running(plan), 1, null, start + 9_000L)
        assertEquals(10f / 210f, result.fraction, 0.00001f)
        assertEquals(200, result.remainingSeconds)
        assertEquals(null, result.phaseRemainingSeconds)
    }

    @Test
    fun staleTimingCannotAdvanceNewRound() {
        val stale = PerformancePhaseTiming(1, PerformanceTimedPhase.SAMPLING, start, 60)
        val result = performanceProgress(PerformanceState.Preparing(plan, 2), 2, stale, start + 70_000L)
        assertEquals(1f / 3f, result.fraction, 0.00001f)
        assertEquals(140, result.remainingSeconds)
        assertEquals(null, result.phaseRemainingSeconds)
    }

    @Test
    fun collectingPreservesCompletedRoundAndLastRoundWaitsForBoundary() {
        val first = performanceProgress(PerformanceState.Collecting(plan, 1), 1, null, start)
        val timing = PerformancePhaseTiming(3, PerformanceTimedPhase.SAMPLING, start, 60)
        val last = performanceProgress(PerformanceState.Running(plan, 3), 3, timing, start + 65_000L)
        assertEquals(1f / 3f, first.fraction, 0.00001f)
        assertEquals(1f, last.fraction, 0.00001f)
        assertTrue(last.awaitingBoundary)
        assertEquals(0, last.remainingSeconds)
        assertEquals(0, last.phaseRemainingSeconds)
        assertEquals(null, first.phaseRemainingSeconds)
    }
}
