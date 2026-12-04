package com.chaners.guiyuan.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceReportTest {
    @Test
    fun measuredReportIsDeterministicAndDoesNotClaimModuleAttribution() {
        val report = PerformanceReport.build(
            state = PerformanceState.Finished(
                duration = PerformanceDuration.STANDARD,
                outcome = CpuOutcome.Measured(
                    CpuMeasurement(
                        pid = 2345,
                        startTicks = 4000L,
                        elapsedMs = 30100L,
                        readUncertaintyMs = 80L,
                        cpuSharePercent = 0.625,
                        processCpuMs = 1875L,
                        coreEquivalentPercent = 6.2292359,
                        rssBeforeBytes = 4194304L,
                        rssAfterBytes = 4505600L,
                        threadsBefore = 58,
                        threadsAfter = 59,
                    ),
                ),
            ),
            generatedAt = "2026-12-05T03:00:00+08:00",
            appBuild = "TEST-BUILD",
        )
        assertTrue(report.contains("installedAppBuild=TEST-BUILD"))
        assertTrue(report.contains("systemUiRuntimeBuild=unverified"))
        assertTrue(report.contains("systemUiModuleGeneration=unverified"))
        assertTrue(report.contains("guiyuanExclusiveAttribution=false"))
        assertTrue(report.contains("batteryEnergyMeasured=false"))
        assertTrue(report.contains("allCoreCpuTimeSharePercent=0.6250"))
        assertTrue(report.contains("singleCoreEquivalentPercent=6.2292"))
        assertTrue(report.contains("rssBeforeBytes=4194304"))
        assertTrue(report.contains("processStartTicks=4000"))
        assertFalse(report.contains("status=unavailable"))
    }

    @Test
    fun unavailableReportPreservesReasonInsteadOfInventingMetrics() {
        val report = PerformanceReport.build(
            state = PerformanceState.Finished(
                duration = PerformanceDuration.QUICK,
                outcome = CpuOutcome.Unavailable(CpuFailure.PROCESS_RESTARTED),
            ),
            generatedAt = "2026-12-05T03:00:00+08:00",
            appBuild = "TEST-BUILD",
        )
        assertTrue(report.contains("requestedDurationSeconds=15"))
        assertTrue(report.contains("reason=PROCESS_RESTARTED"))
        assertTrue(report.contains("status=unavailable"))
        assertFalse(report.contains("processCpuMs=0"))
        assertFalse(report.contains("pid="))
    }
}
