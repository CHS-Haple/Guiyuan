package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.ActivitySummary
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceLifecycleEvidenceTest {
    private companion object {
        const val SESSION_KEY = "sessionId"
        const val BUILD_KEY = "build"
    }

    private val build = "fixture"
    private val session = "fixture-4321-current"
    private val token = "123e4567-e89b-42d3-a456-426614174000"
    private val request = ActivityRequest(token, 10_000L, 42_000L)
    private val sample = ModuleActivitySample(
        ActivitySummary(token, 10_300L, 42_000L, 5, 1, 2, 3), build, session,
    )

    private fun stage(
        name: String = "cold.compatibility",
        start: Long = 1_000_000_000L,
        duration: Long = 8_000_000L,
        tid: Int = 4321,
        overrides: Map<String, String> = emptyMap(),
    ): String = DiagProtocol.format(
        "performance.lifecycleStage", "performanceLifecycle", "returned",
        mapOf("stage" to name, "startedBootNs" to start.toString(),
            "durationNs" to duration.toString(), "linuxTid" to tid.toString(),
            SESSION_KEY to session, BUILD_KEY to build, "healthSnapshot" to "false") + overrides,
    )

    @Test
    fun keepsOnlyLatestValidNamedStageOfMatchingGenerationBeforeCaptureEnd() {
        val lines = listOf(
            stage(duration = 3),
            stage("cold.runtimeBindings", start = 500_000_000L),
            stage(duration = 12_000_000L),
            stage("reload.old.retirement", overrides = mapOf(SESSION_KEY to "fixture-4321-retired")),
            stage("cold.networkSource", overrides = mapOf(BUILD_KEY to "wrong")),
            stage("cold.batterySource", duration = -1),
            stage("cold.islandSource", start = 42_000_000_000L, duration = 2_000_000L),
            stage("cold.statusHostHook", tid = 0),
            stage("unknown.path"),
        )
        val result = requireNotNull(lifecycleStages(lines, sample))
        assertEquals(listOf("cold.runtimeBindings", "cold.compatibility"), result.map { it.stage })
        assertEquals(12_000_000L, result.last().durationNs)
        assertNull(lifecycleStages(emptyList(), sample))
    }

    @Test
    fun acceptsNewReloadBoundariesAndRetainsLegacyNames() {
        val names = listOf(
            "cold.bindDiagnostics", "cold.bindFeatures", "cold.bindVisuals", "cold.sandboxBindRequest",
            "reload.new.bindDiagnostics", "reload.new.bindFeatures", "reload.new.bindVisuals",
            "reload.new.sandboxBindRequest", "reload.new.batterySource", "reload.new.networkSource",
            "reload.new.presentationSources", "reload.new.homePresentation", "reload.new.statusIconObserver",
            "reload.new.controlCenterSource", "reload.new.islandSource", "reload.new.runtimeBindings",
            "reload.new.sourceInstallation",
        )
        val lines = names.mapIndexed { index, name -> stage(name, start = 1_000_000_000L + index * 10_000_000L) }
        assertEquals(names, lifecycleStages(lines, sample)?.map { it.stage })
    }

    @Test
    fun tokenScopedLogReadCarriesEarlierStageAndFrozenReportExportsIt() {
        val summary = DiagProtocol.format("performance.activitySummary", "performance", "complete", mapOf(
            "requestToken" to token, SESSION_KEY to session, BUILD_KEY to build,
            "observedFromElapsedMs" to "10300", "observedUntilElapsedMs" to "42000",
            "modelEvaluations" to "5", "modelChanges" to "1",
            "redrawRequests" to "2", "completedDraws" to "3",
        ))
        val lines = listOf(stage(), summary)
        val result = RootShell.Result(exitCode = 0, output = lines.joinToString("\n"), timedOut = false, error = null)
        val snapshot = DiagLogReader.Snapshot(DiagLogReader.Source.LspModules, result, lines, lines)
        val observed = requireNotNull(parseVerifiedModuleActivitySummary(snapshot, request, 4321))
        assertEquals(1, observed.lifecycleStages?.size)
        assertNull(parseVerifiedModuleActivitySummary(snapshot.copy(result = result.copy(truncated = true)), request, 4321))
        assertEquals(observed, Json.decodeFromString<ModuleActivitySample>(Json.encodeToString(observed)))
        assertNull(Json.decodeFromString<ModuleActivitySample>(Json.encodeToString(sample)).lifecycleStages)
        val report = PerformanceReport.build(
            PerformanceState.Finished(
                planPerformance(PerformanceScenario.CONTROL_CENTER, 120_000L),
                listOf(PerformanceRound(CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE), ModuleActivityOutcome.Measured(observed))),
            ), generatedAt = "2026-12-06T00:00:00Z",
        )
        assertTrue(report.contains("lifecycleStage=cold.compatibility,1000000000,8000000,4321"))
        assertTrue(report.contains("lifecycleReturnedIsNotHookSuccess=true"))
        assertTrue(report.contains("lifecycleNotWholeProcessStartup=true"))
        assertTrue(report.contains("lifecycleSandboxBindRequestMayPostToMain=true"))
    }
}
