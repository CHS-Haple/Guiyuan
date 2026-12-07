package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.RedrawOriginEvidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceFindingsTest {
    private val plan = planPerformance(PerformanceScenario.IDLE_APP, 120_000L, PerformanceMode.QUICK)

    private fun round(): PerformanceRound {
        val cpu = measuredPerformanceFixture(2.0)
        val sample = (cpu as CpuOutcome.Measured).value.copy(startElapsedMs = 1_000L, endElapsedMs = 61_000L)
        val summary = ActivitySummary(
            "token", 1_000L, 61_000L, 5, 1, 2, 3,
            modelTiming = ActivityPathTiming(5, 8_000_000L, 4_000_000L),
            drawTiming = ActivityPathTiming(3, 6_000_000L, 3_000_000L),
            redrawEvidence = RedrawOriginEvidence(2, 0, 0, 0, 0, 0, 1, 7),
        )
        return PerformanceRound(CpuOutcome.Measured(sample), ModuleActivityOutcome.Measured(ModuleActivitySample(summary, "build", "generation")))
    }

    @Test
    fun summaryOnlyUsesMeasuredPathsAndRealSkippedRequests() {
        val evidence = requireNotNull(performanceFindings(PerformanceState.Finished(plan, listOf(round()))))
        assertEquals(ModulePathFinding(5, 8_000_000, 4_000_000), evidence.model)
        assertEquals(ModulePathFinding(3, 6_000_000, 3_000_000), evidence.draw)
        assertEquals(7L, evidence.avoidedVisibilityInvalidations)
    }

    @Test
    fun missingOptionalEvidenceIsNotZeroAndInterruptedOrMismatchedWindowsAreNotAggregated() {
        val round = round()
        val observed = (round.activity as ModuleActivityOutcome.Measured).value
        val missing = round.copy(activity = ModuleActivityOutcome.Measured(observed.copy(
            summary = observed.summary.copy(modelTiming = null, redrawEvidence = null),
        )))
        val evidence = requireNotNull(performanceFindings(PerformanceState.Finished(plan, listOf(missing))))
        assertNull(evidence.model)
        assertNull(evidence.avoidedVisibilityInvalidations)
        assertNull(performanceFindings(PerformanceState.Cancelled(plan, listOf(round))))
        val short = round.copy(activity = ModuleActivityOutcome.Measured(observed.copy(
            summary = observed.summary.copy(observedFromElapsedMs = 20_000),
        )))
        assertNull(performanceFindings(PerformanceState.Finished(plan, listOf(short))))
    }

    @Test
    fun completedRoundEvidenceSurvivesRejectedSeriesAndIndependentCpuFailure() {
        val recorded = round().copy(issue = PerformanceInterruption.ENVIRONMENT_CHANGED)
        val interrupted = PerformanceState.Interrupted(plan, PerformanceInterruption.ENVIRONMENT_CHANGED, listOf(recorded))
        assertNull(performanceFindings(interrupted))
        val observation = requireNotNull(singleRoundFindings(recorded))
        assertEquals(ModulePathFinding(5, 8_000_000L, 4_000_000L), observation.model)
        assertEquals(ModulePathFinding(3, 6_000_000L, 3_000_000L), observation.draw)
        assertEquals(observation, singleRoundFindings(recorded.copy(outcome = CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE))))
        val measured = (recorded.activity as ModuleActivityOutcome.Measured).value
        val missing = recorded.copy(activity = ModuleActivityOutcome.Measured(measured.copy(
            summary = measured.summary.copy(modelTiming = null),
        )))
        assertNull(requireNotNull(singleRoundFindings(missing)).model)
        assertEquals(observation.draw, requireNotNull(singleRoundFindings(missing)).draw)
    }

    @Test
    fun completeSeriesUsesTotalsAndPeakNotSumOfPeaks() {
        val round = round()
        val standard = planPerformance(PerformanceScenario.IDLE_APP, 120_000L, PerformanceMode.STANDARD)
        val evidence = requireNotNull(performanceFindings(PerformanceState.Finished(standard, List(3) { round })))
        assertEquals(ModulePathFinding(15, 24_000_000, 4_000_000), evidence.model)
        assertEquals(21L, evidence.avoidedVisibilityInvalidations)
        assertNull(performanceFindings(PerformanceState.Finished(standard, listOf(round))))
        val observed = (round.activity as ModuleActivityOutcome.Measured).value
        val changed = round.copy(activity = ModuleActivityOutcome.Measured(observed.copy(runtimeSessionId = "different")))
        assertNull(performanceFindings(PerformanceState.Finished(standard, listOf(round, round, changed))))
    }

}
