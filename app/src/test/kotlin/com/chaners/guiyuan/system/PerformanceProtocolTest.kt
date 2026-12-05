package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceProtocolTest {
    @Test
    fun homeSelectsOnlyWholeFixedProtocols() {
        val scenario = PerformanceScenario.IDLE_HOME
        assertNull(planPerformance(scenario, null).protocol)
        assertNull(planPerformance(scenario, 15_000L).protocol)
        assertNull(planPerformance(scenario, 29_999L).protocol)
        assertEquals(PerformanceProtocol.HOME_IDLE_15, planPerformance(scenario, 30_000L).protocol)
        assertEquals(PerformanceProtocol.HOME_IDLE_15, planPerformance(scenario, 59_999L).protocol)
        assertEquals(PerformanceProtocol.HOME_IDLE_30, planPerformance(scenario, 60_000L).protocol)
        assertEquals(PerformanceProtocol.HOME_IDLE_30, planPerformance(scenario, 119_999L).protocol)
        assertEquals(PerformanceProtocol.HOME_IDLE_60, planPerformance(scenario, 120_000L).protocol)
    }

    @Test
    fun shortTimeoutNeverSilentlyChangesScenario() {
        assertNull(planPerformance(PerformanceScenario.CONTROL_CENTER, 30_000L).protocol)
        assertEquals(PerformanceProtocol.CC_30, planPerformance(PerformanceScenario.CONTROL_CENTER, 60_000L).protocol)
        assertEquals(PerformanceProtocol.APP_IDLE_60, planPerformance(PerformanceScenario.IDLE_APP, 15_000L).protocol)
        assertEquals(PerformanceProtocol.APP_IDLE_60, planPerformance(PerformanceScenario.IDLE_APP, null).protocol)
    }

    @Test
    fun guidedControlCenterCyclesCoverFixedWindow() {
        val protocol = PerformanceProtocol.CC_30
        assertEquals(5, protocol.guidedCycles)
        assertEquals(6, protocol.guidedCycleSeconds)
        assertEquals(protocol.duration.seconds, protocol.guidedCycles * requireNotNull(protocol.guidedCycleSeconds))
        assertNull(PerformanceProtocol.APP_IDLE_60.guidedCycleSeconds)
        assertNull(PerformanceProtocol.HOME_IDLE_60.guidedCycleSeconds)
    }
}
