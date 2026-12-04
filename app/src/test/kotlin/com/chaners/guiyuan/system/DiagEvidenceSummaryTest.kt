package com.chaners.guiyuan.system

import com.chaners.guiyuan.settings.DiagLevel
import java.time.OffsetDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val TEST_HOOK_COMPONENT = "statusHostHook"
private const val TEST_SESSION_CURRENT = "current"

class DiagEvidenceSummaryTest {
    @Test
    fun summarizesCurrentSessionWithoutClaimingNativeViewTree() {
        val entries = listOf(
            event("W", "hook.install", TEST_HOOK_COMPONENT, "old", "bounds" to "old"),
            event("W", "hook.install", TEST_HOOK_COMPONENT, TEST_SESSION_CURRENT, "bounds" to "0,0,10,10"),
            event("I", "scene.update", "scene", TEST_SESSION_CURRENT),
        )
        val report = DiagReport.build(snapshot(entries))
        assertTrue(report.contains("[Diagnostic evidence]"))
        assertTrue(report.contains("structuredEntries=2"))
        assertTrue(report.contains("warningEntries=1"))
        assertTrue(report.contains("hookRelatedEntries=1"))
        assertTrue(report.contains("lifecycleRelatedEntries=1"))
        assertTrue(report.contains("geometryFieldEntries=1"))
        assertTrue(report.contains("nativeViewTree=not-collected"))
        assertFalse(report.contains("fields=bounds=old"))
        assertTrue(report.contains("source=existing-session-events-only"))
        assertTrue(report.contains("state=unknown fields="))
    }

    @Test
    fun keepsOnlyFortyMostRecentRelevantEntriesAndBoundsFields() {
        val entries = (1..53).map { index ->
            event(
                "E", "hook.error", TEST_HOOK_COMPONENT, TEST_SESSION_CURRENT,
                "index" to index.toString(),
                "oversized" to "x".repeat(120),
            )
        }
        val report = DiagEvidenceSummary.reportLines(snapshot(entries)).joinToString("\n")
        assertTrue(report.contains("structuredEntries=53"))
        assertTrue(report.contains("notableEntries=40"))
        assertTrue(report.contains("notable[39]="))
        assertFalse(report.contains("notable[40]="))
        assertFalse(report.contains("index=1,"))
        assertFalse(report.contains("x".repeat(81)))
    }

    @Test
    fun emptySessionHasZeroCountsAndNoNotableEntries() {
        val report = DiagEvidenceSummary.reportLines(snapshot(emptyList()))
        assertTrue(report.contains("structuredEntries=0"))
        assertTrue(report.contains("warningEntries=0"))
        assertTrue(report.contains("errorEntries=0"))
        assertTrue(report.contains("notableEntries=0"))
        assertFalse(report.any { it.startsWith("notable[") })
    }

    @Test
    fun ordinaryReportDoesNotIncludeExtraAnalysis() {
        val report = DiagReport.build(
            snapshot(listOf(event("W", "hook.error", TEST_HOOK_COMPONENT, TEST_SESSION_CURRENT)))
                .copy(level = DiagLevel.General),
        )
        assertFalse(report.contains("[Diagnostic evidence]"))
    }


    @Test
    fun renderLatencyUsesUniqueCurrentSystemUiTracesAndSeparatesInvalidStages() {
        fun sample(id: Int, elapsed: String, stage: String = "null", session: String = TEST_SESSION_CURRENT) =
            event(
                "I", "pipeline.latency", "renderLatency", session,
                "traceId" to id.toString(),
                "sampling" to "latest-visible-change-only",
                "sourceToDrawUs" to elapsed,
                "stateToModelUs" to stage,
            )

        val lines = listOf(
            sample(1, "99999", session = "old"),
            sample(1, "100", "-5"),
            sample(2, "200", "bad"),
            sample(2, "200", "bad"),
            sample(3, "400", "20"),
        )
        val captured = snapshot(lines)
        val current = captured.copy(log = captured.log.copy(
            source = DiagLogReader.Source.LogcatFallback,
            liveSystemUiPids = setOf("17495"),
        ))
        val report = DiagReport.build(current)
        assertTrue(report.contains("[Render latency summary]"))
        assertTrue(report.contains("uniqueTraces=3"))
        assertTrue(report.contains("sourceToDrawUs n=3 missingOrMalformed=0 negative=0 p50=200 p95=400 p99=400 max=400"))
        assertTrue(report.contains("stateToModelUs n=1 missingOrMalformed=1 negative=1 p50=20 p95=20 p99=20 max=20"))
        assertFalse(report.contains("max=99999"))
        assertTrue(RenderLatencySummary.reportLines(captured).contains("status=unavailable"))
        assertFalse(DiagReport.build(current.copy(level = DiagLevel.General)).contains("[Render latency summary]"))
    }

    @Test
    fun renderLatencyKeepsOnlyLatestBoundedTraceWindow() {
        val lines = (1..1100).map { id ->
            event(
                "I", "pipeline.latency", "renderLatency", TEST_SESSION_CURRENT,
                "traceId" to id.toString(),
                "sampling" to "latest-visible-change-only",
                "sourceToDrawUs" to id.toString(),
            )
        }
        val captured = snapshot(lines)
        val result = RenderLatencySummary.reportLines(captured.copy(log = captured.log.copy(
            source = DiagLogReader.Source.LogcatFallback,
            liveSystemUiPids = setOf("17495"),
        )))
        assertTrue(result.contains("uniqueTraces=1024"))
        assertTrue(result.contains("sampleLimitReached=true"))
        assertTrue(result.contains("sourceToDrawUs n=1024 missingOrMalformed=0 negative=0 p50=588 p95=1049 p99=1090 max=1100"))
    }

    private fun event(
        level: String,
        event: String,
        component: String,
        session: String,
        vararg fields: Pair<String, String>,
    ): String =
        "10-04 12:38:57.185 17495 17495 " + level + " CombinedStatus: " +
            DiagProtocol.format(
                event = event,
                component = component,
                fields = (fields.toMap() + ("sessionId" to session)),
            )

    private fun snapshot(lines: List<String>): DiagSnapshot =
        DiagSnapshot(
            env = RuntimeEnv(
                manufacturer = "Xiaomi",
                device = "test",
                model = "test",
                codename = "test",
                androidVersion = "17",
                sdk = 37,
                osVersion = "test",
                sysUiVersion = "test",
                sysUiVersionCode = null,
            ),
            level = DiagLevel.Detailed,
            log = DiagLogReader.Snapshot(
                source = DiagLogReader.Source.LspModules,
                result = RootShell.Result(0, lines.joinToString("\n"), false, null),
                lines = lines,
                sessionLines = lines,
            ),
            runtimeEvents = RuntimeEventSnapshot.fromLines(lines),
            entries = lines.map(DiagLogParser::parse),
            capturedAt = OffsetDateTime.parse("2026-10-08T22:00:00+08:00"),
        )
}
