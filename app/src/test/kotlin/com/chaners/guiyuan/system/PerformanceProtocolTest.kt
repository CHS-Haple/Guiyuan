package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceProtocolTest {
    @Test
    fun retiredHomeScenarioCannotBePlanned() {
        assertEquals(listOf(PerformanceScenario.IDLE_APP, PerformanceScenario.CONTROL_CENTER, PerformanceScenario.FREE_REPRODUCTION, PerformanceScenario.JANK_TRACE), PerformanceScenario.selectable)
        assertNull(planPerformance(PerformanceScenario.IDLE_HOME, 120_000L).protocol)
    }

    @Test
    fun shortTimeoutNeverSilentlyChangesScenario() {
        assertNull(planPerformance(PerformanceScenario.CONTROL_CENTER, 30_000L).protocol)
        assertEquals(PerformanceProtocol.CC_APP_30, planPerformance(PerformanceScenario.CONTROL_CENTER, 60_000L).protocol)
        assertEquals(PerformanceProtocol.APP_IDLE_60, planPerformance(PerformanceScenario.IDLE_APP, 15_000L).protocol)
        assertEquals(PerformanceProtocol.APP_IDLE_60, planPerformance(PerformanceScenario.IDLE_APP, null).protocol)
    }

    @Test
    fun tracingIsExplicitShortExploratoryWorkload() {
        val trace = planPerformance(PerformanceScenario.JANK_TRACE, 120_000L)
        assertEquals(PerformanceProtocol.JANK_TRACE_30, trace.protocol)
        assertEquals(PerformanceMode.QUICK, trace.mode)
        assertEquals(30, trace.protocol?.duration?.seconds)
        assertEquals(10, trace.protocol?.preparationSeconds)
        assertEquals(20_000, PerfettoTraceCapture.DURATION_MS)
        assertEquals(false, trace.scenario.requiresVisibleHost)
        assertEquals(true, trace.scenario.exploratory)
    }

    @Test
    fun guidedControlCenterCyclesCoverFixedWindow() {
        val protocol = PerformanceProtocol.CC_APP_30
        assertEquals(5, protocol.guidedCycles)
        assertEquals(6, protocol.guidedCycleSeconds)
        assertEquals(protocol.duration.seconds, protocol.guidedCycles * requireNotNull(protocol.guidedCycleSeconds))
        assertNull(PerformanceProtocol.APP_IDLE_60.guidedCycleSeconds)
        assertNull(PerformanceProtocol.HOME_IDLE_60.guidedCycleSeconds)
    }
}
