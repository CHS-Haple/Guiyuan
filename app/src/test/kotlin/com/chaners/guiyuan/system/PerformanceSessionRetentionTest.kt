package com.chaners.guiyuan.system

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Test task admission and retained terminal evidence without a device or real-time delays. */
class PerformanceSessionRetentionTest {
    @Test
    fun focusLossRetainsTerminalReasonAndReleasesAdmissionBeforeRetry() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        var starts = 0
        lateinit var owner: PerformanceSession
        var observerClosedWhileBusy = false
        owner = PerformanceSession(
            measure = { _, onWindowStarted ->
                starts++
                onWindowStarted()
                entered.complete(Unit)
                awaitCancellation()
            },
            scope = this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.observation = {
                    AutoCloseable { observerClosedWhileBusy = owner.busy.value }
                }
            },
        )
        owner.selectMode(PerformanceMode.QUICK)
        owner.start()
        entered.await()
        assertTrue(owner.busy.value)
        assertNotNull(owner.phaseTiming.value)
        owner.interrupt(PerformanceInterruption.WINDOW_FOCUS_LOST)
        owner.busy.first { !it }
        val interrupted = owner.state.value as PerformanceState.Interrupted
        assertEquals(PerformanceInterruption.WINDOW_FOCUS_LOST, interrupted.reason)
        assertTrue(observerClosedWhileBusy)
        assertSame(interrupted, owner.lastResult.value?.state)
        assertEquals(null, owner.phaseTiming.value)
        owner.select(PerformanceScenario.CONTROL_CENTER)
        assertSame(interrupted, owner.lastResult.value?.state)
        assertFalse(owner.busy.value)
        owner.start()
        owner.cancel()
        owner.busy.first { !it }
        assertTrue(owner.state.value is PerformanceState.Cancelled)
        assertEquals(1, starts)
    }

    @Test
    fun newResultKeepsItsOwnImmutableReportContext() = runBlocking {
        val owner = PerformanceSession(
            measure = { _, started ->
                started()
                CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
            },
            scope = this,
            prepare = {},
            environment = TestPerformanceEnvironment(),
        )
        owner.selectMode(PerformanceMode.QUICK)
        owner.start()
        owner.busy.first { !it }
        val first = requireNotNull(owner.lastResult.value)
        assertNotNull(first.reportContext?.startedAt)
        assertNotNull(first.reportContext?.endedAt)
        owner.select(PerformanceScenario.CONTROL_CENTER)
        assertSame(first, owner.lastResult.value)
        owner.start()
        owner.busy.first { !it }
        val second = requireNotNull(owner.lastResult.value)
        assertEquals(PerformanceScenario.IDLE_APP, first.state.scenario)
        assertEquals(PerformanceScenario.CONTROL_CENTER, second.state.scenario)
        assertSame(owner.state.value, second.state)
        assertEquals(listOf(second, first), owner.historyAccess.history.value.records)
        assertTrue(owner.historyAccess.deleteHistory(setOf(second.id)))
        assertEquals(listOf(first), owner.historyAccess.history.value.records)
        assertEquals(null, owner.lastResult.value)
        assertSame(second.state, owner.state.value)
    }
}
