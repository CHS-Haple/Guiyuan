package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.ActivitySummary
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceExploratoryTest {
    private val free = planPerformance(PerformanceScenario.FREE_REPRODUCTION, 120_000L, PerformanceMode.STANDARD)
    private val failedCpu = CpuOutcome.Unavailable(CpuFailure.TIMING_UNCERTAIN)
    private val captureTime = "2026-12-06T00:00:00Z"

    private fun capturedRound(start: Long = 1_000L, end: Long = 61_000L): PerformanceRound {
        val summary = ActivitySummary(
            "token", start, end, 2L, 1L, 1L, 2L,
            modelTiming = ActivityPathTiming(2L, 6_000_000L, 4_000_000L),
        )
        return PerformanceRound(
            failedCpu,
            ModuleActivityOutcome.Measured(ModuleActivitySample(summary, "build", "build-20-generation")),
            before = stablePerformanceConditions,
            after = stablePerformanceConditions,
            configMatched = true,
        )
    }

    @Test
    fun freeReproductionKeepsSingleManualWindowWithoutForcedVisibleHost() {
        assertEquals(PerformanceMode.QUICK, free.mode)
        assertEquals(PerformanceProtocol.FREE_MANUAL_V6, free.protocol)
        assertNull(free.protocol?.duration)
        assertEquals(0, free.protocol?.preparationSeconds)
        assertNull(free.protocol?.guidedCycleSeconds)
        assertFalse(free.scenario.requiresVisibleHost)
        assertTrue(PerformanceScenario.IDLE_APP.requiresVisibleHost)
        assertTrue(PerformanceScenario.CONTROL_CENTER.requiresVisibleHost)
    }

    @Test
    fun usableModuleEvidenceDoesNotDependOnSuccessfulCpuWindowForExploration() {
        val round = capturedRound()
        val findings = requireNotNull(performanceFindings(PerformanceState.Finished(free, listOf(round))))
        assertEquals(ModulePathFinding(2, 6_000_000, 4_000_000), findings.model)
        assertTrue(performanceFindings(PerformanceState.Finished(free, listOf(capturedRound(end = 3_000L)))) != null)
        val legacy = free.copy(protocol = PerformanceProtocol.FREE_SCREEN_ON_60_V5)
        assertNull(performanceFindings(PerformanceState.Finished(legacy, listOf(capturedRound(end = 57_999L)))))
        assertTrue(performanceFindings(PerformanceState.Finished(legacy, listOf(capturedRound(end = 58_000L)))) != null)
        val fixed = planPerformance(PerformanceScenario.IDLE_APP, 120_000L, PerformanceMode.QUICK)
        assertNull(performanceFindings(PerformanceState.Finished(fixed, listOf(round))))
    }

    @Test
    fun freshIdentityDoesNotOverrideExplicitRestartOrMismatchedProcess() {
        val cpu = measuredPerformanceFixture(2.0)
        val sample = cpu.value
        val identity = CpuSnapshot(sample.pid, sample.startTicks, 1L, 2L, null, null)
        assertEquals(sample.pid, exploratoryActivityPid(failedCpu, identity))
        assertEquals(sample.pid, exploratoryActivityPid(cpu, identity))
        assertNull(exploratoryActivityPid(failedCpu, null))
        assertNull(exploratoryActivityPid(CpuOutcome.Unavailable(CpuFailure.PROCESS_RESTARTED), identity))
        assertNull(exploratoryActivityPid(cpu, identity.copy(startTicks = identity.startTicks + 1)))
        assertNull(exploratoryActivityPid(cpu, identity.copy(pid = identity.pid + 1)))
    }

    @Test
    fun reportAndHistoryRetainRawEvidenceWithoutPretendingFreeWorkloadIsComparable() {
        val state = PerformanceState.Finished(free, listOf(capturedRound()))
        val report = PerformanceReport.build(state, generatedAt = captureTime)
        assertTrue(report.contains("automationMode=user-reproduction"))
        assertTrue(report.contains("requestedDurationSeconds=not-applicable"))
        assertTrue(report.contains("completionPolicy=user"))
        assertTrue(report.contains("protocolVersion=6"))
        assertTrue(report.contains("externalScreenOnAllowed=true"))
        assertTrue(report.contains("homeNavigationPolicy=false"))
        assertTrue(report.contains("exploratoryWorkloadComparable=false"))
        assertTrue(report.contains("backgroundProcessSurvivalGuaranteed=false"))
        assertTrue(report.contains("modelTotalObservedNs=6000000"))
        assertTrue(report.contains("reason=TIMING_UNCERTAIN"))
        val record = PerformanceResultSnapshot(state, PerformanceReportContext(
            startedAt = captureTime, protocolVersion = PerformanceProtocol.VERSION,
        ))
        val comparison = comparePerformanceHistory(record, record)
        assertEquals(ComparisonStatus.WORKLOAD_UNVERIFIED, comparison.status)
        assertTrue(comparison.values.any { it.earlier != null })
        assertTrue(comparison.values.all { it.relativeChange() == null })
    }

    @Test
    fun traceWorkloadNeverClaimsExploratoryComparisonAndIncludesRawTraceReceipt() {
        val tracePlan = planPerformance(PerformanceScenario.JANK_TRACE, 120_000L)
        val summary = ActivitySummary("token", 1_000L, 31_000L, 2L, 1L, 1L, 2L)
        val receipt = PerfettoTraceReceipt(
            TraceCaptureStatus.SAVED, 1_000_000_000L, 21_000_000_000L,
            "Guiyuan-Trace-test.perfetto-trace", 230_000L,
            exitCode = 0, stderrExcerpt = "Trace written into the output file",
        )
        val round = PerformanceRound(
            failedCpu, ModuleActivityOutcome.Measured(ModuleActivitySample(summary, "build", "build-20-generation")),
            trace = receipt, before = stablePerformanceConditions, after = stablePerformanceConditions,
            configMatched = true,
        )
        val state = PerformanceState.Finished(tracePlan, listOf(round))
        val report = PerformanceReport.build(state, generatedAt = captureTime)
        assertTrue(report.contains("requestedPerfettoTrace=true"))
        assertTrue(report.contains("requestedPerfettoDurationMs=20000"))
        assertTrue(report.contains("automationMode=user-trace-reproduction"))
        assertTrue(report.contains("traceStatus=SAVED"))
        assertTrue(report.contains("traceSavedBytes=230000"))
        assertTrue(report.contains("traceSavedName=Guiyuan-Trace-test.perfetto-trace"))
        assertTrue(report.contains("traceSavedDirectory=${PerfettoTraceCapture.outputDirectory}"))
        assertTrue(report.contains("traceCommandOutputExcerpt=Trace written into the output file"))
        assertFalse(report.contains("traceCommandErrorExcerpt="))
        assertFalse(report.contains("traceLocation="))
        assertFalse(report.contains("traceOutputDirectory="))
        assertTrue(report.contains("traceCompletenessAndFrameSourcesNotVerified=true"))
        val record = PerformanceResultSnapshot(state, PerformanceReportContext(
            startedAt = captureTime, protocolVersion = PerformanceProtocol.VERSION,
        ))
        val comparison = comparePerformanceHistory(record, record)
        assertEquals(ComparisonStatus.WORKLOAD_UNVERIFIED, comparison.status)
        assertTrue(comparison.values.all { it.relativeChange() == null })
    }

    @Test
    fun externalWorkloadStillHonorsExplicitCancellationAndClosesObservation() = runBlocking {
        var closed = false
        val session = PerformanceSession(
            { _, onWindowStarted -> onWindowStarted(); awaitCancellation() },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment().apply {
                observation = { AutoCloseable { closed = true } }
            },
        )
        session.select(PerformanceScenario.FREE_REPRODUCTION)
        session.start()
        yield()
        assertTrue(session.state.value is PerformanceState.Running)
        session.cancel()
        repeat(4) { yield() }
        assertEquals(PerformanceState.Cancelled(free), session.state.value)
        assertTrue(closed)
    }

    @Test
    fun explicitFinishProducesFinishedRecordInsteadOfCancellation() = runBlocking {
        var completedEndpoint = false
        val session = PerformanceSession(
            { _, _ -> error("fixed sampler must not run") },
            this,
            prepare = {},
            environment = TestPerformanceEnvironment(),
            measureManual = { started, end ->
                started()
                end()
                completedEndpoint = true
                measuredPerformanceFixture(2.0)
            },
        )
        session.select(PerformanceScenario.FREE_REPRODUCTION)
        session.start()
        yield()
        assertTrue(session.state.value is PerformanceState.Running)
        assertNull(session.phaseTiming.value?.deadlineMs)
        assertFalse(completedEndpoint)
        session.finishManual()
        repeat(6) { yield() }
        assertTrue(completedEndpoint)
        assertTrue(session.state.value is PerformanceState.Finished)
    }
}
