package com.chaners.guiyuan.system

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceSessionTest {
    private fun plan(scenario: PerformanceScenario) = planPerformance(scenario, 120_000L)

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
        assertEquals(PerformanceState.Running(plan(PerformanceScenario.CONTROL_CENTER)), owner.state.value)
        val outcome = CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        gate.complete(outcome)
        yield()
        yield()
        assertEquals(PerformanceState.Finished(plan(PerformanceScenario.CONTROL_CENTER), outcome), owner.state.value)
    }

    @Test
    fun cancellingBeforeCoroutineStartsClearsAdmission() = runBlocking {
        val owner = PerformanceSession({ awaitCancellation() }, this, prepare = {})
        owner.start()
        owner.cancel()
        repeat(4) { yield() }
        assertEquals(PerformanceState.Cancelled(plan(PerformanceScenario.IDLE_APP)), owner.state.value)
        owner.select(PerformanceScenario.CONTROL_CENTER)
        owner.start()
        assertTrue(owner.state.value is PerformanceState.Preparing)
        owner.cancel()
        repeat(4) { yield() }
        assertEquals(PerformanceState.Cancelled(plan(PerformanceScenario.CONTROL_CENTER)), owner.state.value)
    }

    @Test
    fun preparationDoesNotStartSamplingAndCanBeCancelled() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var starts = 0
        val owner = PerformanceSession({ starts++; awaitCancellation() }, this, prepare = { gate.await() })
        owner.start()
        yield()
        assertEquals(PerformanceState.Preparing(plan(PerformanceScenario.IDLE_APP)), owner.state.value)
        assertEquals(0, starts)
        owner.cancel()
        repeat(4) { yield() }
        assertEquals(PerformanceState.Cancelled(plan(PerformanceScenario.IDLE_APP)), owner.state.value)
    }

    @Test
    fun screenOffInterruptsAndClosesObserverBeforeRetry() = runBlocking {
        var onOff: (() -> Unit)? = null
        var closed = 0
        val owner = PerformanceSession(
            { awaitCancellation() }, this, prepare = {},
            observeScreenOff = { callback ->
                onOff = callback
                AutoCloseable { closed++ }
            },
        )
        owner.start()
        yield()
        requireNotNull(onOff).invoke()
        owner.start()
        repeat(4) { yield() }
        assertEquals(1, closed)
        assertEquals(
            PerformanceState.Interrupted(plan(PerformanceScenario.IDLE_APP), PerformanceInterruption.SCREEN_NONINTERACTIVE),
            owner.state.value,
        )
    }

    @Test
    fun changedTimeoutRequiresNewConfirmation() = runBlocking {
        var timeout = 120_000L
        val owner = PerformanceSession({ error("must not sample") }, this, readTimeout = { timeout })
        owner.select(PerformanceScenario.IDLE_HOME)
        val expected = owner.proposedPlan()
        timeout = 30_000L
        owner.start(expected)
        assertEquals(
            PerformanceState.Interrupted(planPerformance(PerformanceScenario.IDLE_HOME, timeout), PerformanceInterruption.PLAN_CHANGED),
            owner.state.value,
        )
    }
    @Test
    fun noninteractiveDeviceDoesNotStartPreparationOrSampling() = runBlocking {
        var closed = false
        val owner = PerformanceSession(
            { error("must not sample") }, this,
            prepare = { error("must not prepare") },
            interactive = { false },
            observeScreenOff = { AutoCloseable { closed = true } },
        )
        owner.start()
        repeat(4) { yield() }
        assertTrue(closed)
        assertEquals(
            PerformanceState.Interrupted(plan(PerformanceScenario.IDLE_APP), PerformanceInterruption.SCREEN_NONINTERACTIVE),
            owner.state.value,
        )
    }

    @Test
    fun changedTimeoutDuringPreparationPreventsSampling() = runBlocking {
        var timeout = 120_000L
        val owner = PerformanceSession(
            { error("must not sample") }, this,
            readTimeout = { timeout },
            prepare = { timeout = 30_000L },
        )
        owner.select(PerformanceScenario.IDLE_HOME)
        owner.start()
        repeat(4) { yield() }
        assertEquals(
            PerformanceState.Interrupted(plan(PerformanceScenario.IDLE_HOME), PerformanceInterruption.PLAN_CHANGED),
            owner.state.value,
        )
    }
}
