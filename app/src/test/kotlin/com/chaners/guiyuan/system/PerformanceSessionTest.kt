package com.chaners.guiyuan.system

import com.chaners.guiyuan.settings.FeatureCfg
import com.chaners.guiyuan.settings.RuntimeSnapshot
import com.chaners.guiyuan.settings.VisualCfg
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceSessionTest {
    private val unexpectedSample = "must not sample"
    private fun plan(scenario: PerformanceScenario) = planPerformance(scenario, 120_000L)

    @Test
    fun onlyOneSessionRunsAndSelectionCannotChangeDuringSampling() = runBlocking {
        val gate = CompletableDeferred<CpuOutcome>()
        var starts = 0
        val owner = PerformanceSession({ _, onWindowStarted -> onWindowStarted(); starts++; gate.await() }, this, prepare = {})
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
        val owner = PerformanceSession({ _, onWindowStarted -> onWindowStarted(); awaitCancellation() }, this, prepare = {})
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
        val owner = PerformanceSession({ _, onWindowStarted -> onWindowStarted(); starts++; awaitCancellation() }, this, prepare = { gate.await() })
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
            { _, onWindowStarted -> onWindowStarted(); awaitCancellation() }, this, prepare = {},
            observeInterruptions = { callback ->
                onOff = callback
                AutoCloseable { closed++ }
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
    fun changedTimeoutRequiresNewConfirmation() = runBlocking {
        var timeout = 120_000L
        val owner = PerformanceSession({ _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) }, this, readTimeout = { timeout })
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
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) }, this,
            prepare = { error("must not prepare") },
            interactive = { false },
            observeInterruptions = { AutoCloseable { closed = true } },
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
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) }, this,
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

    private val stableConditions = PerformanceConditions(0, 300, 0, false, 1, 100, 0)
    private val stableConfig = RuntimeSnapshot(0, 0, "General", FeatureCfg(), 0L, VisualCfg())

    private fun measured(percent: Double) = CpuOutcome.Measured(
        CpuMeasurement(20, 10L, 60_000L, 30L, 0.1, 1L, percent, 1L, 1L, 1, 1),
    )

    @Test
    fun standardModeRunsExactlyThreeFixedRounds() = runBlocking {
        val windows = mutableListOf<PerformanceDuration>()
        val owner = PerformanceSession(
            { duration, onWindowStarted -> onWindowStarted(); windows += duration; measured(windows.size.toDouble()) },
            this, prepare = {}, conditions = { stableConditions }, config = { stableConfig },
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
            { _, onWindowStarted -> onWindowStarted(); samples++; measured(1.0) }, this,
            prepare = { preparations++ },
            conditions = { stableConditions.copy(plugged = if (preparations > 1) 1 else 0) },
            config = { stableConfig },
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
            { _, onWindowStarted -> onWindowStarted(); samples++; if (samples == 2) { second.complete(Unit); awaitCancellation() }; measured(1.0) },
            this, prepare = {}, conditions = { stableConditions }, config = { stableConfig },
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
    fun missingEnvironmentBlocksStandardBeforeSampling() = runBlocking {
        val owner = PerformanceSession({ _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) }, this, prepare = {})
        owner.start()
        repeat(4) { yield() }
        val result = owner.state.value as PerformanceState.Interrupted
        assertEquals(PerformanceInterruption.ENVIRONMENT_UNAVAILABLE, result.reason)
        assertTrue(result.rounds.isEmpty())
    }

    @Test
    fun chargingEventInterruptsBeforeEndpointsCanHideChange() = runBlocking {
        var signal: ((PerformanceInterruption) -> Unit)? = null
        var closed = false
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); awaitCancellation() }, this, prepare = {},
            conditions = { stableConditions }, config = { stableConfig },
            observeInterruptions = { callback ->
                signal = callback
                AutoCloseable { closed = true }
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
    fun severeThermalStatusBlocksStandardBeforeSampling() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) }, this, prepare = {},
            conditions = { stableConditions.copy(thermalStatus = 3) }, config = { stableConfig },
        )
        owner.start()
        repeat(4) { yield() }
        assertEquals(PerformanceInterruption.THERMAL_LIMIT, (owner.state.value as PerformanceState.Interrupted).reason)
    }

    @Test
    fun failedHomeLaunchNeverStartsSampling() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) }, this,
            prepare = { error("must not prepare") },
            requestHome = { false },
        )
        owner.select(PerformanceScenario.IDLE_HOME)
        owner.start()
        repeat(4) { yield() }
        assertEquals(PerformanceInterruption.HOME_LAUNCH_FAILED, (owner.state.value as PerformanceState.Interrupted).reason)
    }

    @Test
    fun appIdleDoesNotRequestHome() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE) }, this,
            prepare = {}, requestHome = { error("must not navigate") },
        )
        owner.selectMode(PerformanceMode.QUICK)
        owner.start()
        repeat(4) { yield() }
        assertTrue(owner.state.value is PerformanceState.Finished)
    }

    @Test
    fun preparationChecksRejectSevereThermalAndMissingEvidence() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) }, this,
            conditions = { stableConditions.copy(thermalStatus = 3) }, config = { stableConfig },
        )
        assertEquals(PerformanceInterruption.THERMAL_LIMIT, owner.preflightIssue(owner.proposedPlan()))
        val unknown = PerformanceSession({ _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) }, this)
        assertEquals(PerformanceInterruption.ENVIRONMENT_UNAVAILABLE, unknown.preflightIssue(unknown.proposedPlan()))
    }

    @Test
    fun homeRequestWithoutHostDepartureNeverSamples() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) }, this, prepare = {},
            requestHome = { true }, externalHostVisible = { true },
        )
        owner.select(PerformanceScenario.IDLE_HOME)
        owner.start()
        repeat(4) { yield() }
        assertEquals(PerformanceInterruption.HOST_STILL_VISIBLE, (owner.state.value as PerformanceState.Interrupted).reason)
    }

    @Test
    fun returningToAppInterruptsExternalWorkload() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); entered.complete(Unit); awaitCancellation() }, this, prepare = {},
            externalHostVisible = { false },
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
        val owner = PerformanceSession({ _, onWindowStarted -> onWindowStarted(); gate.await() }, this, prepare = {}, externalHostVisible = { true })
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
            { _, onWindowStarted -> onWindowStarted(); samples++; measured(2.0) }, this, prepare = {},
            conditions = { stableConditions.copy(plugged = if (samples == 0) 0 else 1) },
            config = { stableConfig },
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
            { _, onWindowStarted -> onWindowStarted(); samples++; CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE) }, this,
            prepare = {}, conditions = { stableConditions }, config = { stableConfig },
        )
        owner.start()
        repeat(6) { yield() }
        val result = owner.state.value as PerformanceState.Finished
        assertEquals(1, samples)
        assertEquals(1, result.rounds.size)
        assertEquals(null, cpuRepeatability(result.plan, result.rounds))
    }
}
