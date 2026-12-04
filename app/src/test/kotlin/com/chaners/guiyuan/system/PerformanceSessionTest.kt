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
        val owner = PerformanceSession({ starts++; gate.await() }, this)
        owner.select(PerformanceDuration.QUICK)
        owner.start()
        owner.start()
        owner.select(PerformanceDuration.EXTENDED)
        yield()
        assertEquals(1, starts)
        assertEquals(PerformanceState.Running(PerformanceDuration.QUICK), owner.state.value)
        val outcome = CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        gate.complete(outcome)
        yield()
        yield()
        assertEquals(PerformanceState.Finished(PerformanceDuration.QUICK, outcome), owner.state.value)
    }

    @Test
    fun cancellingBeforeCoroutineStartsClearsAdmission() = runBlocking {
        val owner = PerformanceSession({ awaitCancellation() }, this)
        owner.start()
        owner.cancel()
        repeat(4) { yield() }
        assertEquals(PerformanceState.Cancelled(PerformanceDuration.STANDARD), owner.state.value)
        owner.select(PerformanceDuration.EXTENDED)
        owner.start()
        assertTrue(owner.state.value is PerformanceState.Running)
        owner.cancel()
        repeat(4) { yield() }
        assertEquals(PerformanceState.Cancelled(PerformanceDuration.EXTENDED), owner.state.value)
    }
}
