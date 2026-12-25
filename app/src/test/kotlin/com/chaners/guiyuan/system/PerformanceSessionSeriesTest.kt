package com.chaners.guiyuan.system

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceSessionSeriesTest {
    private fun plan(scenario: PerformanceScenario) = planPerformance(scenario, 120_000L)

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
    fun naturalChangesRetainAllStandardRoundsWithoutStrictAggregation() = runBlocking {
        var samples = 0
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); samples++; measuredPerformanceFixture(2.0) },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.readConditions = {
                    stablePerformanceConditions.copy(
                        thermalStatus = if (samples == 0) 1 else 0,
                        temperatureTenths = 471 + samples,
                        brightness = 100 + samples,
                        displayModeRefreshMilliHz = if (samples == 0) 60_000 else 120_000,
                    )
                }
                this.readConfig = { stablePerformanceConfig }
            },
        )
        owner.start()
        repeat(6) { yield() }
        val result = owner.state.value as PerformanceState.Finished
        assertEquals(3, result.rounds.size)
        assertTrue(result.rounds.all { it.issue == null })
        assertTrue(result.rounds.first().hasEnvironmentVariation)
        assertEquals(null, cpuRepeatability(result.plan, result.rounds))
    }

    @Test
    fun completedFinalRoundIsNotInterruptedByEndpointMismatch() = runBlocking {
        var samples = 0
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); samples++; measuredPerformanceFixture(2.0) },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.readConditions = { stablePerformanceConditions.copy(orientation = if (samples == 0) 1 else 2) }
                this.readConfig = { stablePerformanceConfig }
            },
        )
        owner.selectMode(PerformanceMode.QUICK)
        owner.start()
        repeat(6) { yield() }
        val result = owner.state.value as PerformanceState.Finished
        assertEquals(1, result.rounds.size)
        assertEquals(PerformanceInterruption.ENVIRONMENT_CHANGED, result.rounds.single().issue)
        assertTrue(result.rounds.single().outcome is CpuOutcome.Measured)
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
