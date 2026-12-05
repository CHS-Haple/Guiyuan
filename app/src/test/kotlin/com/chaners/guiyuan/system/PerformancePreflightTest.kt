package com.chaners.guiyuan.system

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformancePreflightTest {
    private val unexpectedSample = "must not sample"
    private fun plan(scenario: PerformanceScenario) = planPerformance(scenario, 120_000L)

    @Test
    fun changedTimeoutRequiresNewConfirmation() = runBlocking {
        var timeout = 120_000L
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) },
            this,
            environment = TestPerformanceEnvironment().apply {
                this.timeout = { timeout }
            },
        )
        owner.select(PerformanceScenario.CONTROL_CENTER)
        val expected = owner.proposedPlan()
        timeout = 30_000L
        owner.start(expected)
        assertEquals(
            PerformanceState.Interrupted(planPerformance(PerformanceScenario.CONTROL_CENTER, timeout), PerformanceInterruption.PLAN_CHANGED),
            owner.state.value,
        )
    }

    @Test
    fun noninteractiveDeviceDoesNotStartPreparationOrSampling() = runBlocking {
        var closed = false
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) },
            this,
            prepare = { error("must not prepare") },
            environment = TestPerformanceEnvironment().apply {
                this.screenInteractive = { false }
                this.observation = { AutoCloseable { closed = true } }
            },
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
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) },
            this,
            prepare = { timeout = 30_000L },
            environment = TestPerformanceEnvironment().apply {
                this.timeout = { timeout }
            },
        )
        owner.select(PerformanceScenario.CONTROL_CENTER)
        owner.start()
        repeat(4) { yield() }
        assertEquals(
            PerformanceState.Interrupted(plan(PerformanceScenario.CONTROL_CENTER), PerformanceInterruption.PLAN_CHANGED),
            owner.state.value,
        )
    }

    @Test
    fun missingEnvironmentBlocksStandardBeforeSampling() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment(),
        )
        owner.start()
        repeat(4) { yield() }
        val result = owner.state.value as PerformanceState.Interrupted
        assertEquals(PerformanceInterruption.ENVIRONMENT_UNAVAILABLE, result.reason)
        assertTrue(result.rounds.isEmpty())
    }

    @Test
    fun severeThermalStatusBlocksStandardBeforeSampling() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.readConditions = { stablePerformanceConditions.copy(thermalStatus = 3) }
                this.readConfig = { stablePerformanceConfig }
            },
        )
        owner.start()
        repeat(4) { yield() }
        assertEquals(PerformanceInterruption.THERMAL_LIMIT, (owner.state.value as PerformanceState.Interrupted).reason)
    }

    @Test
    fun failedHomeLaunchNeverStartsSampling() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) },
            this,
            prepare = { error("must not prepare") },
            environment = TestPerformanceEnvironment().apply {
                this.launchHome = { false }
            },
        )
        owner.select(PerformanceScenario.CONTROL_CENTER)
        owner.start()
        repeat(4) { yield() }
        assertEquals(PerformanceInterruption.HOME_LAUNCH_FAILED, (owner.state.value as PerformanceState.Interrupted).reason)
    }

    @Test
    fun preparationChecksRejectSevereThermalAndMissingEvidence() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) },
            this,
            environment = TestPerformanceEnvironment().apply {
                this.readConditions = { stablePerformanceConditions.copy(thermalStatus = 3) }
                this.readConfig = { stablePerformanceConfig }
            },
        )
        assertEquals(PerformanceInterruption.THERMAL_LIMIT, owner.preflightIssue(owner.proposedPlan()))
        val unknown = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) },
            this,
            environment = TestPerformanceEnvironment(),
        )
        assertEquals(PerformanceInterruption.ENVIRONMENT_UNAVAILABLE, unknown.preflightIssue(unknown.proposedPlan()))
    }

    @Test
    fun homeRequestWithoutHostDepartureNeverSamples() = runBlocking {
        val owner = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); error(unexpectedSample) },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                this.launchHome = { true }
                this.hostVisible = { true }
            },
        )
        owner.select(PerformanceScenario.CONTROL_CENTER)
        owner.start()
        repeat(4) { yield() }
        assertEquals(PerformanceInterruption.HOST_STILL_VISIBLE, (owner.state.value as PerformanceState.Interrupted).reason)
    }
}
