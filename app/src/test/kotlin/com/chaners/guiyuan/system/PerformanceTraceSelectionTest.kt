package com.chaners.guiyuan.system

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceTraceSelectionTest {
    @Test
    fun traceSelectionPublishesImmediatelyWithoutReadingEnvironmentOrStartingWork() = runBlocking {
        var timeoutReads = 0
        var samples = 0
        val environment = TestPerformanceEnvironment().apply {
            timeout = { timeoutReads++; 120_000L }
        }
        val session = PerformanceSession(
            { _, _ -> samples++; CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE) },
            this,
            prepare = {},
            environment = environment,
        )
        for (scenario in PerformanceScenario.selectable) {
            session.select(scenario)
            val initial = session.state.value.plan
            val readsBeforeToggle = timeoutReads
            session.selectSystemTrace(true)
            assertEquals(initial.copy(systemTrace = true), session.state.value.plan)
            assertTrue(session.state.value.plan.requestsTrace)
            session.selectSystemTrace(false)
            assertEquals(initial.copy(systemTrace = false), session.state.value.plan)
            assertFalse(session.state.value.plan.requestsTrace)
            session.selectSystemTrace(true)
            assertTrue(session.state.value.plan.systemTrace)
            session.selectSystemTrace(false)
            assertEquals(readsBeforeToggle, timeoutReads)
            assertFalse(session.busy.value)
        }
        assertEquals(0, samples)
    }

    @Test
    fun preparationStillRefreshesTimeoutAfterTraceSelection() = runBlocking {
        var timeout = 120_000L
        val environment = TestPerformanceEnvironment().apply { this.timeout = { timeout } }
        val session = PerformanceSession(
            { _, _ -> CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE) },
            this,
            prepare = {},
            environment = environment,
        )
        session.select(PerformanceScenario.CONTROL_CENTER)
        session.selectSystemTrace(true)
        val selected = session.state.value.plan
        timeout = 15_000L
        assertEquals(PerformanceProtocol.CC_APP_30_V8, selected.protocol)
        val refreshed = session.checks.proposedPlan()
        assertEquals(null, refreshed.protocol)
        assertTrue(refreshed.systemTrace)
        assertEquals(PerformanceInterruption.PLAN_CHANGED, session.checks.preflightIssue(selected))
        assertEquals(selected, session.state.value.plan)
    }
}
