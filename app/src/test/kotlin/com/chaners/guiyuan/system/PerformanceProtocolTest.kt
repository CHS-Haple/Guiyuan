package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceProtocolTest {
    @Test
    fun retiredHomeScenarioCannotBePlanned() {
        assertEquals(listOf(PerformanceScenario.IDLE_APP, PerformanceScenario.CONTROL_CENTER, PerformanceScenario.FREE_REPRODUCTION), PerformanceScenario.selectable)
        assertNull(planPerformance(PerformanceScenario.IDLE_HOME, 120_000L).protocol)
    }

    @Test
    fun shortTimeoutNeverSilentlyChangesScenario() {
        assertNull(planPerformance(PerformanceScenario.CONTROL_CENTER, 30_000L).protocol)
        assertEquals(PerformanceProtocol.CC_APP_30_V8, planPerformance(PerformanceScenario.CONTROL_CENTER, 60_000L).protocol)
        assertEquals(PerformanceProtocol.APP_IDLE_60_V8, planPerformance(PerformanceScenario.IDLE_APP, 15_000L).protocol)
        assertEquals(PerformanceProtocol.APP_IDLE_60_V8, planPerformance(PerformanceScenario.IDLE_APP, null).protocol)
    }

    @Test
    fun controlledProtocolV8RecordsPowerEventsOnlyInQuickMode() {
        val quick = planPerformance(PerformanceScenario.IDLE_APP, 60_000L, PerformanceMode.QUICK)
        val standard = quick.copy(mode = PerformanceMode.STANDARD)
        assertEquals(8, quick.protocol?.version)
        assertEquals(5, quick.protocol?.preparationSeconds)
        assertEquals(true, quick.recordsEnvironmentChange(PerformanceInterruption.CHARGING_CHANGED))
        assertEquals(false, quick.recordsEnvironmentChange(PerformanceInterruption.ORIENTATION_CHANGED))
        assertEquals(false, standard.recordsEnvironmentChange(PerformanceInterruption.CHARGING_CHANGED))
        assertEquals(false, quick.copy(protocol = PerformanceProtocol.APP_IDLE_60_V5).recordsPowerChanges)
    }

    @Test
    fun legacyTracingRemainsReadableButIsNotSelectable() {
        val trace = planPerformance(PerformanceScenario.JANK_TRACE, 120_000L)
        assertEquals(PerformanceProtocol.JANK_TRACE_30_V5, trace.protocol)
        assertEquals(PerformanceMode.QUICK, trace.mode)
        assertEquals(30, trace.protocol?.duration?.seconds)
        assertEquals(0, trace.protocol?.preparationSeconds)
        assertEquals(20_000, PerfettoTraceCapture.DURATION_MS)
        assertEquals(false, trace.scenario.requiresVisibleHost)
        assertEquals(true, trace.scenario.exploratory)
        assertEquals(true, trace.requestsTrace)
        assertEquals(false, trace.scenario in PerformanceScenario.selectable)
    }

    @Test
    fun optionalTracingDoesNotChangeScenarioDurationOrMode() {
        for (scenario in PerformanceScenario.selectable) {
            val plain = planPerformance(scenario, 120_000L)
            val traced = planPerformance(scenario, 120_000L, systemTrace = true)
            assertEquals(plain.copy(systemTrace = true), traced)
            assertEquals(false, plain.requestsTrace)
            assertEquals(true, traced.requestsTrace)
        }
    }

    @Test
    fun tracedFreeReproductionReportHasIndependentNativeBound() {
        val plan = planPerformance(PerformanceScenario.FREE_REPRODUCTION, 120_000L, systemTrace = true)
        val report = PerformanceReport.build(PerformanceState.Finished(plan, emptyList()))
        assertEquals(true, report.contains("completionPolicy=user"))
        assertEquals(true, report.contains("requestedDurationSeconds=not-applicable"))
        assertEquals(true, report.contains("traceCompletionPolicy=sample-boundary-or-native-limit"))
        assertEquals(true, report.contains("traceNativeLimitMs=600000"))
        assertEquals(true, report.contains("traceFileLimitBytes=268435456"))
    }

    @Test
    fun preparationDependsOnScenarioAndPreservesHistoricalProtocols() {
        assertEquals(5, PerformanceProtocol.APP_IDLE_60_V5.preparationSeconds)
        assertEquals(3, PerformanceProtocol.CC_APP_30_V5.preparationSeconds)
        assertEquals(0, PerformanceProtocol.FREE_SCREEN_ON_60_V5.preparationSeconds)
        assertEquals(0, PerformanceProtocol.JANK_TRACE_30_V5.preparationSeconds)
        assertEquals(10, PerformanceProtocol.APP_IDLE_60.preparationSeconds)
        assertEquals(10, PerformanceProtocol.CC_APP_30.preparationSeconds)
        assertEquals(10, PerformanceProtocol.FREE_SCREEN_ON_60.preparationSeconds)
        assertEquals(10, PerformanceProtocol.JANK_TRACE_30.preparationSeconds)
        assertEquals(5, PerformanceProtocol.VERSION)
    }

    @Test
    fun guidedControlCenterCyclesCoverFixedWindow() {
        val protocol = PerformanceProtocol.CC_APP_30_V5
        assertEquals(5, protocol.guidedCycles)
        assertEquals(6, protocol.guidedCycleSeconds)
        assertEquals(requireNotNull(protocol.duration).seconds, protocol.guidedCycles * requireNotNull(protocol.guidedCycleSeconds))
        assertNull(PerformanceProtocol.APP_IDLE_60_V5.guidedCycleSeconds)
        assertNull(PerformanceProtocol.HOME_IDLE_60.guidedCycleSeconds)
    }

    @Test
    fun freeReproductionHasNoPlannedDurationAndKeepsLegacyProtocols() {
        val free = planPerformance(PerformanceScenario.FREE_REPRODUCTION, 120_000L)
        assertEquals(PerformanceProtocol.FREE_MANUAL_V7, free.protocol)
        assertEquals(true, free.protocol?.manual)
        assertEquals(7, free.protocol?.version)
        assertEquals(true, free.protocol?.allowsEnvironmentChanges)
        assertEquals(6, PerformanceProtocol.FREE_MANUAL_V6.version)
        assertEquals(true, PerformanceProtocol.FREE_MANUAL_V6.manual)
        assertEquals(false, PerformanceProtocol.FREE_MANUAL_V6.allowsEnvironmentChanges)
        assertEquals(false, PerformanceProtocol.APP_IDLE_60_V5.allowsEnvironmentChanges)
        assertEquals(false, PerformanceProtocol.CC_APP_30_V5.allowsEnvironmentChanges)
        assertNull(free.protocol?.duration)
        assertEquals(60, PerformanceProtocol.FREE_SCREEN_ON_60_V5.duration?.seconds)
    }
}
