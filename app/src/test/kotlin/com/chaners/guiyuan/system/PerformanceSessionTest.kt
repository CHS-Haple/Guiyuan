package com.chaners.guiyuan.system

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceSessionTest {
    @Test
    fun onlyOneSessionRunsAndSelectionCannotChangeDuringSampling() = runBlocking {
        val gate = CompletableDeferred<CpuOutcome>()
        var starts = 0
        val owner = PerformanceSession({ starts++; gate.await() }, this, prepare = {})
        owner.select(PerformanceScenario.CONTROL_CENTER)
        owner.start()
        owner.start()
        owner.select(PerformanceScenario.IDLE_HOME)
        yield()
        assertEquals(1, starts)
        assertEquals(PerformanceState.Running(PerformanceScenario.CONTROL_CENTER), owner.state.value)
        val outcome = CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        gate.complete(outcome)
        yield()
        yield()
        assertEquals(PerformanceState.Finished(PerformanceScenario.CONTROL_CENTER, outcome), owner.state.value)
    }

    @Test
    fun cancellingBeforeCoroutineStartsClearsAdmission() = runBlocking {
        val owner = PerformanceSession({ awaitCancellation() }, this, prepare = {})
        owner.start()
        owner.cancel()
        repeat(4) { yield() }
        assertEquals(PerformanceState.Cancelled(PerformanceScenario.IDLE_HOME), owner.state.value)
        owner.select(PerformanceScenario.CONTROL_CENTER)
        owner.start()
        assertTrue(owner.state.value is PerformanceState.Preparing)
        owner.cancel()
        repeat(4) { yield() }
        assertEquals(PerformanceState.Cancelled(PerformanceScenario.CONTROL_CENTER), owner.state.value)
    }

    @Test
    fun preparationDoesNotStartSamplingAndCanBeCancelled() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var starts = 0
        val owner = PerformanceSession({ starts++; awaitCancellation() }, this, prepare = { gate.await() })
        owner.start()
        yield()
        assertEquals(PerformanceState.Preparing(PerformanceScenario.IDLE_HOME), owner.state.value)
        assertEquals(0, starts)
        owner.cancel()
        repeat(4) { yield() }
        assertEquals(PerformanceState.Cancelled(PerformanceScenario.IDLE_HOME), owner.state.value)
    }
}
