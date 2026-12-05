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
        assertEquals(PerformanceProtocol.CC_APP_30, planPerformance(PerformanceScenario.CONTROL_CENTER, 60_000L).protocol)
        assertEquals(PerformanceProtocol.APP_IDLE_60, planPerformance(PerformanceScenario.IDLE_APP, 15_000L).protocol)
        assertEquals(PerformanceProtocol.APP_IDLE_60, planPerformance(PerformanceScenario.IDLE_APP, null).protocol)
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
