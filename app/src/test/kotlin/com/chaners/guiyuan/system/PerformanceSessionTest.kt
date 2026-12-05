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
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); starts++; gate.await() },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment(),
        )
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
        assertEquals(PerformanceState.Finished(plan(PerformanceScenario.CONTROL_CENTER), listOf(PerformanceRound(outcome))), owner.state.value)
    }

    @Test
    fun cancellingBeforeCoroutineStartsClearsAdmission() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); awaitCancellation() },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment(),
        )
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
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); starts++; awaitCancellation() },
            this,
            prepare = { gate.await() },
            environment = TestPerformanceEnvironment(),
        )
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
        var onOff: ((PerformanceInterruption) -> Unit)? = null
        var closed = 0
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); awaitCancellation() },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.observation = { callback ->
                    onOff = callback
                    AutoCloseable { closed++ }
                }
            },
        )
        owner.selectMode(PerformanceMode.QUICK)
        owner.start()
        yield()
        requireNotNull(onOff).invoke(PerformanceInterruption.SCREEN_NONINTERACTIVE)
        owner.start()
        repeat(4) { yield() }
        assertEquals(1, closed)
        assertEquals(
            PerformanceState.Interrupted(planPerformance(PerformanceScenario.IDLE_APP, 120_000L, PerformanceMode.QUICK), PerformanceInterruption.SCREEN_NONINTERACTIVE),
            owner.state.value,
        )
    }

    @Test
    fun standardModeRunsExactlyThreeFixedRounds() = runBlocking {
        val windows = mutableListOf<PerformanceDuration>()
        val owner = PerformanceSession(
            { duration, onWindowStarted -> onWindowStarted(); windows += duration; measuredPerformanceFixture(windows.size.toDouble()) },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.readConditions = { stablePerformanceConditions }
                this.readConfig = { stablePerformanceConfig }
            },
        )
        owner.start()
        repeat(6) { yield() }
        val result = owner.state.value as PerformanceState.Finished
        assertEquals(List(3) { PerformanceDuration.EXTENDED }, windows)
        assertEquals(3, result.rounds.size)
        assertEquals(PerformanceRepeatability(2.0, 1.0, 3.0), cpuRepeatability(result.plan, result.rounds))
    }

    @Test
    fun changingConditionsBetweenRoundsPreservesFirstSample() = runBlocking {
        var preparations = 0
        var samples = 0
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); samples++; measuredPerformanceFixture(1.0) },
            this,
            prepare = { preparations++ },
            environment = TestPerformanceEnvironment().apply {
                this.readConditions = { stablePerformanceConditions.copy(plugged = if (preparations > 1) 1 else 0) }
                this.readConfig = { stablePerformanceConfig }
            },
        )
        owner.start()
        repeat(6) { yield() }
        val result = owner.state.value as PerformanceState.Interrupted
        assertEquals(PerformanceInterruption.ENVIRONMENT_CHANGED, result.reason)
        assertEquals(1, samples)
        assertEquals(1, result.rounds.size)
    }

    @Test
    fun interruptedSecondRoundPreservesCompletedFirstRound() = runBlocking {
        var samples = 0
        val second = CompletableDeferred<Unit>()
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); samples++; if (samples == 2) { second.complete(Unit); awaitCancellation() }; measuredPerformanceFixture(1.0) },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.readConditions = { stablePerformanceConditions }
                this.readConfig = { stablePerformanceConfig }
            },
        )
        owner.start()
        second.await()
        owner.interrupt(PerformanceInterruption.SCREEN_NONINTERACTIVE)
        repeat(6) { yield() }
        val result = owner.state.value as PerformanceState.Interrupted
        assertEquals(1, result.rounds.size)
        assertEquals(PerformanceInterruption.SCREEN_NONINTERACTIVE, result.reason)
    }

    @Test
    fun chargingEventInterruptsBeforeEndpointsCanHideChange() = runBlocking {
        var signal: ((PerformanceInterruption) -> Unit)? = null
        var closed = false
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); awaitCancellation() },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.readConditions = { stablePerformanceConditions }
                this.readConfig = { stablePerformanceConfig }
                this.observation = { callback ->
                    signal = callback
                    AutoCloseable { closed = true }
                }
            },
        )
        owner.start()
        yield()
        requireNotNull(signal).invoke(PerformanceInterruption.CHARGING_CHANGED)
        repeat(4) { yield() }
        assertEquals(PerformanceInterruption.CHARGING_CHANGED, (owner.state.value as PerformanceState.Interrupted).reason)
        assertTrue(closed)
    }

    @Test
    fun appIdleDoesNotRequestHome() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE) },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.launchHome = { error("must not navigate") }
            },
        )
        owner.selectMode(PerformanceMode.QUICK)
        owner.start()
        repeat(4) { yield() }
        assertTrue(owner.state.value is PerformanceState.Finished)
    }

    @Test
    fun returningToAppInterruptsExternalWorkload() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); entered.complete(Unit); awaitCancellation() },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.hostVisible = { false }
            },
        )
        owner.select(PerformanceScenario.CONTROL_CENTER)
        owner.start()
        entered.await()
        owner.onExternalHostVisible()
        repeat(4) { yield() }
        assertEquals(PerformanceInterruption.HOST_RETURNED, (owner.state.value as PerformanceState.Interrupted).reason)
    }

    @Test
    fun appIdleDoesNotTreatHostVisibilityAsExternalInterruption() = runBlocking {
        val gate = CompletableDeferred<CpuOutcome>()
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); gate.await() },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.hostVisible = { true }
            },
        )
        owner.selectMode(PerformanceMode.QUICK)
        owner.start()
        yield()
        owner.onExternalHostVisible()
        assertTrue(owner.state.value is PerformanceState.Running)
        gate.complete(CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE))
        repeat(4) { yield() }
        assertTrue(owner.state.value is PerformanceState.Finished)
    }

    @Test
    fun finalCollectionIgnoresPostObservationInterference() {
        val plan = plan(PerformanceScenario.CONTROL_CENTER)
        val collecting = PerformanceState.Collecting(plan, 1)
        assertEquals(collecting, collecting.stopNext(PerformanceInterruption.HOST_RETURNED))
        assertEquals(collecting, collecting.stopNext(null))
    }

    @Test
    fun intermediateCollectionStopsFutureRoundsWithoutInvalidatingCompletedRound() {
        val plan = plan(PerformanceScenario.IDLE_APP)
        val collecting = PerformanceState.Collecting(plan, 1)
        val interrupted = collecting.stopNext(PerformanceInterruption.SCREEN_NONINTERACTIVE)
        assertTrue(interrupted.stopAfterRound)
        assertEquals(PerformanceInterruption.SCREEN_NONINTERACTIVE, interrupted.reason)
        assertEquals(interrupted, interrupted.stopNext(null))
        val cancelled = collecting.stopNext(null)
        assertTrue(cancelled.stopAfterRound)
        assertEquals(null, cancelled.reason)
    }

    @Test
    fun changedEndpointsRetainRejectedRoundAndStopSeries() = runBlocking {
        var samples = 0
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); samples++; measuredPerformanceFixture(2.0) },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.readConditions = { stablePerformanceConditions.copy(plugged = if (samples == 0) 0 else 1) }
                this.readConfig = { stablePerformanceConfig }
            },
        )
        owner.start()
        repeat(6) { yield() }
        val result = owner.state.value as PerformanceState.Interrupted
        assertEquals(PerformanceInterruption.ENVIRONMENT_CHANGED, result.reason)
        assertEquals(1, samples)
        assertEquals(1, result.rounds.size)
        assertEquals(PerformanceInterruption.ENVIRONMENT_CHANGED, result.rounds.single().issue)
    }

    @Test
    fun unavailableCpuStopsSeriesWithoutFabricatingRemainingRounds() = runBlocking {
        var samples = 0
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); samples++; CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE) },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.readConditions = { stablePerformanceConditions }
                this.readConfig = { stablePerformanceConfig }
            },
        )
        owner.start()
        repeat(6) { yield() }
        val result = owner.state.value as PerformanceState.Finished
        assertEquals(1, samples)
        assertEquals(1, result.rounds.size)
        assertEquals(null, cpuRepeatability(result.plan, result.rounds))
    }
}
