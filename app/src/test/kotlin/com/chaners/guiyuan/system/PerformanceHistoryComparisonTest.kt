package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.ActivityPathTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceHistoryComparisonTest {
    private fun record(
        percent: Double,
        config: String? = "v1:fixture",
        mode: PerformanceMode = PerformanceMode.QUICK,
        activityStart: Long = 1L,
        cpuStart: Long? = 1L,
    ): PerformanceResultSnapshot {
        val plan = planPerformance(PerformanceScenario.IDLE_APP, 120_000L, mode)
        val rounds = List(mode.rounds) {
            PerformanceRound(
                outcome = CpuOutcome.Measured(measuredPerformanceFixture(percent).value.copy(
                    startElapsedMs = cpuStart, endElapsedMs = cpuStart?.plus(60_000L),
                )),
                before = stablePerformanceConditions, after = stablePerformanceConditions, configMatched = true,
                activity = ModuleActivityOutcome.Measured(ModuleActivitySample(
                    ActivitySummary("test", activityStart, 60_001L, 120L, 30L, 24L, 12L),
                    "build", "build-20-fixture",
                )),
            )
        }
        return PerformanceResultSnapshot(
            PerformanceState.Finished(plan, rounds),
            PerformanceReportContext(
                startedAt = "2026-12-05T00:00:00Z",
                device = RuntimeEnv("maker", "name", "model", "code", "17", 37, "OS4", "SystemUI", 10L),
                protocolVersion = requireNotNull(plan.protocol).version,
                appConfigFingerprint = config,
            ),
        )
    }

    @Test
    fun comparesMatchingRecordedConditionsAndNormalizesRates() {
        val comparison = comparePerformanceHistory(record(2.0), record(1.0))
        assertEquals(ComparisonStatus.RECORDED_CONDITIONS_MATCH, comparison.status)
        assertEquals(-50.0, requireNotNull(comparison.values.first().relativeChange()), 0.0)
        assertEquals(2.0, requireNotNull(comparison.values.first { it.metric == ComparisonMetric.MODEL_EVALUATIONS }.earlier), 0.0)
    }

    @Test
    fun incompleteActivityWindowRetainsRawRatesButWithholdsRelativeChange() {
        val earlier = record(2.0)
        val short = comparePerformanceHistory(earlier, record(1.0, activityStart = 30_001L))
        val model = short.values.first { it.metric == ComparisonMetric.MODEL_EVALUATIONS }
        assertEquals(4.0, requireNotNull(model.later), 0.0)
        assertFalse(model.relativeChangeEligible)
        assertNull(model.relativeChange())
        assertEquals(-50.0, requireNotNull(short.values.first().relativeChange()), 0.0)
    }

    private fun timedRecord(
        samples: Long,
        drawSamples: Long = 12L,
        mode: PerformanceMode = PerformanceMode.QUICK,
    ): PerformanceResultSnapshot {
        val source = record(2.0, mode = mode)
        val state = source.state as PerformanceState.Finished
        val round = state.rounds.last()
        val activity = (round.activity as ModuleActivityOutcome.Measured).value
        val summary = activity.summary.copy(
            modelTiming = ActivityPathTiming(samples, samples * 1_000_000L, 1_000_000L),
            drawTiming = ActivityPathTiming(drawSamples, drawSamples * 2_000_000L, 2_000_000L),
        )
        val timed = round.copy(activity = ModuleActivityOutcome.Measured(activity.copy(summary = summary)))
        val complete = timed.copy(activity = ModuleActivityOutcome.Measured(activity.copy(summary = summary.copy(
            modelTiming = ActivityPathTiming(120, 120_000_000L, 1_000_000L),
            drawTiming = ActivityPathTiming(12, 24_000_000L, 2_000_000L),
        ))))
        return source.copy(state = state.copy(rounds = List(mode.rounds - 1) { complete } + timed))
    }

    @Test
    fun partialTimingKeepsRawMeanButWithholdsRelativeChange() {
        val comparison = comparePerformanceHistory(timedRecord(120), timedRecord(60))
        val model = comparison.values.first { it.metric == ComparisonMetric.MODEL_MEAN_MS }
        assertEquals(1.0, requireNotNull(model.later), 0.0)
        assertFalse(model.relativeChangeEligible)
        assertNull(model.relativeChange())
        assertEquals(0.0, requireNotNull(comparison.values.first { it.metric == ComparisonMetric.DRAW_MEAN_MS }.relativeChange()), 0.0)
        assertEquals(0.0, requireNotNull(comparison.values.first { it.metric == ComparisonMetric.MODEL_EVALUATIONS }.relativeChange()), 0.0)
    }

    @Test
    fun timingComparisonRequiresValidCompleteCounts() {
        fun model(later: PerformanceResultSnapshot) = comparePerformanceHistory(timedRecord(120), later)
            .values.first { it.metric == ComparisonMetric.MODEL_MEAN_MS }
        assertEquals(0.0, requireNotNull(model(timedRecord(120)).relativeChange()), 0.0)
        assertNull(model(timedRecord(121)).later)
        assertNull(model(record(2.0)).later)
        assertNull(model(timedRecord(121)).relativeChange())
    }

    @Test
    fun onePartialRoundWithholdsOnlyTheAffectedTimingComparison() {
        val earlier = timedRecord(120, mode = PerformanceMode.STANDARD)
        val later = timedRecord(120, drawSamples = 6, mode = PerformanceMode.STANDARD)
        val comparison = comparePerformanceHistory(earlier, later)
        val draw = comparison.values.first { it.metric == ComparisonMetric.DRAW_MEAN_MS }
        assertEquals(2.0, requireNotNull(draw.later), 0.0)
        assertNull(draw.relativeChange())
        val model = comparison.values.first { it.metric == ComparisonMetric.MODEL_MEAN_MS }
        assertEquals(0.0, requireNotNull(model.relativeChange()), 0.0)
    }

    @Test
    fun nominalWindowGateIncludesThresholdAndRejectsUnknownOrShorterOverlap() {
        val earlier = record(2.0)
        fun eligible(later: PerformanceResultSnapshot) = comparePerformanceHistory(earlier, later)
            .values.first { it.metric == ComparisonMetric.MODEL_EVALUATIONS }.relativeChangeEligible
        assertTrue(eligible(record(1.0, activityStart = 3_001L)))
        assertFalse(eligible(record(1.0, activityStart = 3_002L)))
        assertFalse(eligible(record(1.0, cpuStart = null)))
    }

    private fun guidedRecord(activityStart: Long, hasFullRangeEvidence: Boolean = true): PerformanceResultSnapshot {
        val source = record(2.0)
        val plan = planPerformance(PerformanceScenario.CONTROL_CENTER, 120_000L)
        val round = (source.state as PerformanceState.Finished).rounds.single()
        val cpu = (round.outcome as CpuOutcome.Measured).value
        val activity = (round.activity as ModuleActivityOutcome.Measured).value
        return source.copy(state = PerformanceState.Finished(plan, listOf(round.copy(
            outcome = CpuOutcome.Measured(cpu.copy(elapsedMs = 30_000L, endElapsedMs = 30_001L)),
            activity = ModuleActivityOutcome.Measured(activity.copy(summary = activity.summary.copy(
                observedFromElapsedMs = activityStart,
                observedUntilElapsedMs = 30_001L,
                ccVisibility = com.chaners.guiyuan.performance.CcVisibilityEvidence(10L, 5L),
                ccExpansionEvidence = if (hasFullRangeEvidence)
                    com.chaners.guiyuan.performance.CcExpansionEvidence(60L, 5L) else null,
            ))),
        ))))
    }

    @Test
    fun guidedCpuComparisonRequiresContemporaneousVisibilityEvidence() {
        val earlier = guidedRecord(1L)
        val short = comparePerformanceHistory(earlier, guidedRecord(1_502L))
        assertEquals(ComparisonStatus.RECORDED_CONDITIONS_MATCH, short.status)
        assertEquals(2.0, requireNotNull(short.values.first().later), 0.0)
        assertNull(short.values.first().relativeChange())
        val adequate = comparePerformanceHistory(earlier, guidedRecord(1_501L))
        assertEquals(0.0, requireNotNull(adequate.values.first().relativeChange()), 0.0)
    }

    @Test
    fun guideComparisonDoesNotUpgradeLegacyPairsIntoFullRangeProof() {
        val fullyObserved = guidedRecord(1L)
        val onlyVisibility = guidedRecord(1L, hasFullRangeEvidence = false)
        val comparison = comparePerformanceHistory(fullyObserved, onlyVisibility)
        assertEquals(ComparisonStatus.WORKLOAD_UNVERIFIED, comparison.status)
        assertNull(comparison.values.first().relativeChange())
    }

    @Test
    fun unknownOrChangedConfigurationAndProtocolRemainDistinguishable() {
        assertEquals(ComparisonStatus.CONFIG_UNVERIFIED, comparePerformanceHistory(record(2.0, null), record(1.0)).status)
        assertEquals(ComparisonStatus.CONFIG_DIFFERS, comparePerformanceHistory(record(2.0, "old"), record(1.0)).status)
        assertEquals(ComparisonStatus.PROTOCOL_DIFFERS, comparePerformanceHistory(record(2.0, mode = PerformanceMode.STANDARD), record(1.0)).status)
        assertNull(ComparisonValue(ComparisonMetric.CPU, 0.0, 1.0).relativeChange())
    }

    @Test
    fun displayModeAndTemperatureSpanGateRelativeChange() {
        val earlier = record(2.0)
        val later = record(1.0)
        fun withConditions(conditions: PerformanceConditions): PerformanceResultSnapshot {
            val finished = later.state as PerformanceState.Finished
            return later.copy(state = finished.copy(rounds = finished.rounds.map {
                it.copy(before = conditions, after = conditions)
            }))
        }
        fun compare(conditions: PerformanceConditions) = comparePerformanceHistory(earlier, withConditions(conditions))
        val changed = compare(stablePerformanceConditions.copy(displayModeRefreshMilliHz = 60_000))
        assertEquals(ComparisonStatus.ENVIRONMENT_DIFFERS, changed.status)
        assertNull(changed.values.first().relativeChange())
        val near = compare(stablePerformanceConditions.copy(temperatureTenths = 320))
        assertEquals(ComparisonStatus.RECORDED_CONDITIONS_MATCH, near.status)
        val hot = compare(stablePerformanceConditions.copy(temperatureTenths = 321))
        assertEquals(ComparisonStatus.ENVIRONMENT_DIFFERS, hot.status)
        val unknown = compare(stablePerformanceConditions.copy(temperatureTenths = null))
        assertEquals(ComparisonStatus.ENVIRONMENT_UNVERIFIED, unknown.status)
        val legacy = compare(stablePerformanceConditions.copy(displayModeRefreshMilliHz = null))
        assertEquals(ComparisonStatus.ENVIRONMENT_UNVERIFIED, legacy.status)
        assertEquals(1.0, requireNotNull(legacy.values.first().later), 0.0)
        assertNull(legacy.values.first().relativeChange())
    }

    @Test
    fun observedPowerEventWithMatchingEndpointsRetainsValuesButWithholdsRelativeChange() {
        val earlier = record(2.0)
        val later = record(1.0)
        val state = later.state as PerformanceState.Finished
        val changed = state.rounds.single().copy(observedEnvironmentChanges = listOf(PerformanceInterruption.CHARGING_CHANGED))
        val comparison = comparePerformanceHistory(earlier, later.copy(state = state.copy(rounds = listOf(changed))))
        assertEquals(ComparisonStatus.ENVIRONMENT_DIFFERS, comparison.status)
        assertEquals(1.0, requireNotNull(comparison.values.first().later), 0.0)
        assertTrue(comparison.values.all { it.relativeChange() == null })
    }

    @Test
    fun configurationFingerprintExcludesTransientChangeTimestamp() {
        val fingerprint = performanceConfigFingerprint(stablePerformanceConfig)
        assertEquals(fingerprint, performanceConfigFingerprint(stablePerformanceConfig.copy(changedAtNs = 123L)))
    }
}
