package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceProgressTest {
    private val plan = planPerformance(PerformanceScenario.IDLE_APP, 120_000L)
    private val start = 100_000L

    @Test
    fun preparationContributesToOverallProgress() {
        val timing = PerformancePhaseTiming(1, PerformanceTimedPhase.PREPARATION, start, 5)
        val result = performanceProgress(PerformanceState.Preparing(plan), 1, timing, start + 2_000L)
        assertEquals(2f / 195f, result.fraction, 0.00001f)
        assertEquals(193, result.remainingSeconds)
        assertEquals(3, result.phaseRemainingSeconds)
    }

    @Test
    fun displayWindowInterpolatesSubsecondProgressAndStopsAtDeadline() {
        val state = PerformanceState.Running(plan)
        val timing = PerformancePhaseTiming(1, PerformanceTimedPhase.SAMPLING, start, 60)
        val window = requireNotNull(timedProgressWindow(state, timing))
        listOf(-500L, 0L, 250L, 500L, 1_000L, 59_999L, 60_000L, 65_000L).forEach { offset ->
            assertEquals(
                performanceProgress(state, 1, timing, start + offset).fraction,
                window.fractionAt(start + offset),
                0.00001f,
            )
        }
    }

    @Test
    fun displayWindowRequiresActiveMatchingTimedPhase() {
        val timing = PerformancePhaseTiming(1, PerformanceTimedPhase.SAMPLING, start, 60)
        val state = PerformanceState.Running(plan)
        assertNull(timedProgressWindow(state, null))
        assertNull(timedProgressWindow(state, timing.copy(round = 2)))
        assertNull(timedProgressWindow(state, timing.copy(durationSeconds = null)))
        assertNull(timedProgressWindow(state, timing.copy(durationSeconds = 0)))
        assertNull(timedProgressWindow(state, timing.copy(endedMs = start + 200L)))
        assertNull(timedProgressWindow(PerformanceState.Preparing(plan), timing))
        assertNull(timedProgressWindow(PerformanceState.Collecting(plan, 1), timing))
        assertNull(timedProgressWindow(PerformanceState.Cancelling(plan), timing))
        val preparation = timing.copy(phase = PerformanceTimedPhase.PREPARATION, durationSeconds = 5)
        val window = requireNotNull(timedProgressWindow(PerformanceState.Preparing(plan), preparation))
        assertEquals(2.5f / 195f, window.fractionAt(start + 2_500L), 0.00001f)
    }

    @Test
    fun samplerDoesNotAdvanceUntilFirstReadCompletes() {
        val result = performanceProgress(PerformanceState.Running(plan), 1, null, start + 9_000L)
        assertEquals(5f / 195f, result.fraction, 0.00001f)
        assertEquals(190, result.remainingSeconds)
        assertEquals(null, result.phaseRemainingSeconds)
    }

    @Test
    fun staleTimingCannotAdvanceNewRound() {
        val stale = PerformancePhaseTiming(1, PerformanceTimedPhase.SAMPLING, start, 60)
        val result = performanceProgress(PerformanceState.Preparing(plan, 2), 2, stale, start + 70_000L)
        assertEquals(1f / 3f, result.fraction, 0.00001f)
        assertEquals(130, result.remainingSeconds)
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

    @Test
    fun zeroPreparationStillWaitsForTheSamplingBoundary() {
        val free = planPerformance(PerformanceScenario.FREE_REPRODUCTION, 120_000L).copy(protocol = PerformanceProtocol.FREE_SCREEN_ON_60_V5)
        val waiting = performanceProgress(PerformanceState.Running(free), 1, null, start)
        assertEquals(0f, waiting.fraction, 0.00001f)
        assertEquals(60, waiting.remainingSeconds)
        assertNull(waiting.phaseRemainingSeconds)
        val active = performanceProgress(
            PerformanceState.Running(free), 1,
            PerformancePhaseTiming(1, PerformanceTimedPhase.SAMPLING, start, 60),
            start + 1_000L,
        )
        assertEquals(59, active.phaseRemainingSeconds)
    }

    @Test
    fun guidedSlotsStartOnlyAtActualSamplingBoundary() {
        val cc = planPerformance(PerformanceScenario.CONTROL_CENTER, 120_000L)
        val active = PerformanceState.Running(cc)
        val timing = PerformancePhaseTiming(1, PerformanceTimedPhase.SAMPLING, start, 30)
        assertNull(guidedCcStage(active, null, start))
        assertNull(guidedCcStage(active, timing, start - 1))
        assertNull(guidedCcStage(PerformanceState.Preparing(cc), timing, start))
        assertEquals(GuidedCcStage(1, 6), guidedCcStage(active, timing, start))
        assertEquals(GuidedCcStage(1, 1), guidedCcStage(active, timing, start + 5_999))
        assertEquals(GuidedCcStage(2, 6), guidedCcStage(active, timing, start + 6_000))
        assertEquals(GuidedCcStage(5, 6), guidedCcStage(active, timing, start + 24_000))
        assertEquals(GuidedCcStage(5, 1), guidedCcStage(active, timing, start + 29_999))
        assertNull(guidedCcStage(active, timing, start + 30_000))
    }

    @Test
    fun staleOrWrongWindowsCannotProduceGuidance() {
        val cc = planPerformance(PerformanceScenario.CONTROL_CENTER, 120_000L)
        val active = PerformanceState.Running(cc)
        assertNull(guidedCcStage(active, PerformancePhaseTiming(2, PerformanceTimedPhase.SAMPLING, start, 30), start))
        assertNull(guidedCcStage(active, PerformancePhaseTiming(1, PerformanceTimedPhase.PREPARATION, start, 10), start))
        assertNull(guidedCcStage(active, PerformancePhaseTiming(1, PerformanceTimedPhase.SAMPLING, start, 60), start))
        assertNull(guidedCcStage(PerformanceState.Running(plan), PerformancePhaseTiming(1, PerformanceTimedPhase.SAMPLING, start, 60), start))
    }

    @Test
    fun manualElapsedTimeHasNoDeadlineAndFreezesAtUserCompletion() {
        val timing = PerformancePhaseTiming(1, PerformanceTimedPhase.SAMPLING, start, null)
        assertNull(timing.deadlineMs)
        assertEquals(125_000L, timing.elapsedMs(start + 125_000L))
        assertEquals(3_700_000L, timing.elapsedMs(start + 3_700_000L))
        assertEquals(125_000L, timing.copy(endedMs = start + 125_000L).elapsedMs(start + 500_000L))
    }
}
