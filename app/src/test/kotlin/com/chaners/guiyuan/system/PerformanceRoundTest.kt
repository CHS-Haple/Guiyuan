package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceRoundTest {
    private val conditions = stablePerformanceConditions
    private val plan = planPerformance(PerformanceScenario.IDLE_APP, 30_000L)

    private fun round(percent: Double, pid: Int = 20) = PerformanceRound(
        CpuOutcome.Measured(CpuMeasurement(pid, 10L, 60_000L, 30L, 0.1, 1L, percent, 1L, 1L, 1, 1)),
        before = conditions,
        after = conditions,
        configMatched = true,
    )

    @Test
    fun completeMatchedSeriesHasMedianAndRange() {
        assertEquals(PerformanceRepeatability(2.0, 1.0, 4.0), cpuRepeatability(plan, listOf(round(4.0), round(1.0), round(2.0))))
    }

    @Test
    fun missingOrChangedEvidenceNeverCombines() {
        val first = round(1.0)
        val second = round(2.0)
        val third = round(3.0)
        assertNull(cpuRepeatability(plan, listOf(first, second)))
        assertNull(cpuRepeatability(plan, listOf(first, second, third.copy(configMatched = null))))
        assertNull(cpuRepeatability(plan, listOf(first, second, third.copy(after = conditions.copy(displayModeRefreshMilliHz = 60_000)))))
        assertNull(cpuRepeatability(plan, listOf(first, second, third.copy(after = conditions.copy(temperatureTenths = 321)))))
        assertNull(cpuRepeatability(plan, listOf(first, second, third.copy(after = conditions.copy(displayModeRefreshMilliHz = null)))))
        assertEquals(PerformanceRepeatability(2.0, 1.0, 3.0),
            cpuRepeatability(plan, listOf(first, second, third.copy(after = conditions.copy(temperatureTenths = 320)))))
        assertNull(cpuRepeatability(plan, listOf(first, second, third.copy(after = conditions.copy(plugged = 1)))))
        assertNull(cpuRepeatability(plan, listOf(first, second, third.copy(issue = PerformanceInterruption.ENVIRONMENT_CHANGED))))
        assertNull(cpuRepeatability(plan, listOf(first, second, round(3.0, pid = 21))))
        assertEquals(PerformanceInterruption.PROCESS_CHANGED, roundIdentityIssue(first, round(3.0, pid = 21)))
        assertFalse(conditions.matches(conditions.copy(plugged = null)))
        assertFalse(conditions.changedFrom(conditions.copy(plugged = null)))
    }

    @Test
    fun activityRateUsesActualObservationWindowAndPreservesMissingEvidence() {
        assertEquals(2.0, requireNotNull(activityRate(60L, 5_000L, 35_000L)), 0.000001)
        assertEquals(0.0, requireNotNull(activityRate(0L, 5_000L, 35_000L)), 0.000001)
        assertEquals(0.5, requireNotNull(activityRate(15L, 10_000L, 40_000L)), 0.000001)
        assertNull(activityRate(1L, 5_000L, 5_000L))
        assertNull(activityRate(1L, 5_000L, 4_000L))
        assertNull(activityRate(-1L, 0L, 10L))
        assertNull(activityRate(1L, -1L, 10L))
    }
}
