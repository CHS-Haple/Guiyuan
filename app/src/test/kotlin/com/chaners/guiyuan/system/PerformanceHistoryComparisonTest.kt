package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivitySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceHistoryComparisonTest {
    private fun record(percent: Double, config: String? = "v1:fixture", mode: PerformanceMode = PerformanceMode.QUICK): PerformanceResultSnapshot {
        val plan = planPerformance(PerformanceScenario.IDLE_APP, 120_000L, mode)
        val rounds = List(mode.rounds) {
            PerformanceRound(
                outcome = measuredPerformanceFixture(percent),
                before = stablePerformanceConditions, after = stablePerformanceConditions, configMatched = true,
                activity = ModuleActivityOutcome.Measured(ModuleActivitySample(
                    ActivitySummary("test", 1L, 60_001L, 120L, 30L, 24L, 12L),
                    "build", "build-20-fixture",
                )),
            )
        }
        return PerformanceResultSnapshot(
            PerformanceState.Finished(plan, rounds),
            PerformanceReportContext(
                startedAt = "2026-12-05T00:00:00Z",
                device = RuntimeEnv("maker", "name", "model", "code", "17", 37, "OS4", "SystemUI", 10L),
                protocolVersion = PerformanceProtocol.VERSION,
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
    fun unknownOrChangedConfigurationAndProtocolRemainDistinguishable() {
        assertEquals(ComparisonStatus.CONFIG_UNVERIFIED, comparePerformanceHistory(record(2.0, null), record(1.0)).status)
        assertEquals(ComparisonStatus.CONFIG_DIFFERS, comparePerformanceHistory(record(2.0, "old"), record(1.0)).status)
        assertEquals(ComparisonStatus.PROTOCOL_DIFFERS, comparePerformanceHistory(record(2.0, mode = PerformanceMode.STANDARD), record(1.0)).status)
        assertNull(ComparisonValue(ComparisonMetric.CPU, 0.0, 1.0).relativeChange())
    }

    @Test
    fun configurationFingerprintExcludesTransientChangeTimestamp() {
        val fingerprint = performanceConfigFingerprint(stablePerformanceConfig)
        assertEquals(fingerprint, performanceConfigFingerprint(stablePerformanceConfig.copy(changedAtNs = 123L)))
    }
}
