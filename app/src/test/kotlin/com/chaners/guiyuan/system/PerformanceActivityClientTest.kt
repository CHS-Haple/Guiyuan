package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.ModelLocationEvidence
import com.chaners.guiyuan.performance.ModelField
import com.chaners.guiyuan.performance.ModelSurface
import com.chaners.guiyuan.performance.statePathFixture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceActivityClientTest {
    private val token = "123e4567-e89b-42d3-a456-426614174000"
    private val visibilityReceiptsKey = "ccVisibilityReceipts"
    private val visibilityPairsKey = "ccVisibleHiddenPairs"
    private val redrawSourceOtherKey = "redrawSourceOther"
    private val ccFullRangePairsKey = "ccFullRangeVisibleHiddenPairs"
    private val request = ActivityRequest(token, 10_000L, 42_000L)

    private fun event(
        tokenValue: String = token,
        session: String = "20261204-2041-4321-abc",
        start: String = "10300",
        end: String = "42000",
        extra: Map<String, String> = emptyMap(),
    ): String = DiagProtocol.format(
        event = "performance.activitySummary",
        component = "performance",
        state = "complete",
        fields = mapOf(
            "requestToken" to tokenValue,
            "sessionId" to session,
            "build" to "20261204-2041",
            "observedFromElapsedMs" to start,
            "observedUntilElapsedMs" to end,
            "modelEvaluations" to "99",
            "modelChanges" to "6",
            "redrawRequests" to "12",
            "completedDraws" to "9",
        ) + extra,
    )

    @Test
    fun parsesMatchingTokenCurrentSystemUiPidAndRuntimeGeneration() {
        val observed = parseModuleActivitySummary(listOf(event()), request, 4321)
        assertNotNull(observed)
        assertEquals("20261204-2041", observed?.runtimeBuild)
        assertEquals("20261204-2041-4321-abc", observed?.runtimeSessionId)
        assertEquals(99L, observed?.summary?.modelEvaluations)
        assertEquals(9L, observed?.summary?.completedDraws)
    }

    @Test
    fun rejectsDifferentTokenPidOrRuntimeSession() {
        assertNull(parseModuleActivitySummary(listOf(event(tokenValue = "other")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event()), request, 1234))
        assertNull(parseModuleActivitySummary(listOf(event(session = "missing-4321-x")), request, 4321))
    }

    @Test
    fun rejectsMissingOrLateObservationAndPartialCounters() {
        assertNull(parseModuleActivitySummary(listOf(event(start = "9000")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event(end = "41500")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event(end = "50000")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event(start = "42000", end = "43000")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event(start = "42001", end = "44000")), request, 4321))
        assertNotNull(parseModuleActivitySummary(listOf(event(start = "41999", end = "44000")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event().replace("modelChanges=6", "modelChanges=-1")), request, 4321))
        assertNull(parseModuleActivitySummary(emptyList(), request, 4321))
        assertNull(parseModuleActivitySummary(
            listOf(event().replace("schema=2", "schema=1")), request, 4321,
        ))
    }

    @Test
    fun incompleteOrFailedLogReadCannotProduceMeasuredActivity() {
        fun snapshot(result: RootShell.Result): DiagLogReader.Snapshot =
            DiagLogReader.Snapshot(
                source = DiagLogReader.Source.LspModules,
                result = result,
                lines = listOf(event()),
                sessionLines = listOf(event()),
            )

        val valid = RootShell.Result(
            exitCode = 0,
            output = event(),
            timedOut = false,
            error = null,
        )
        assertNotNull(parseVerifiedModuleActivitySummary(snapshot(valid), request, 4321))
        assertNull(parseVerifiedModuleActivitySummary(snapshot(valid.copy(truncated = true)), request, 4321))
        assertNull(parseVerifiedModuleActivitySummary(snapshot(valid.copy(exitCode = 1)), request, 4321))
        assertNull(parseVerifiedModuleActivitySummary(snapshot(valid.copy(timedOut = true)), request, 4321))
        assertNull(parseVerifiedModuleActivitySummary(snapshot(valid.copy(error = "access-denied")), request, 4321))
        assertTrue(valid.isSuccess)
        assertEquals(ModuleActivityOutcome.Unavailable(ModuleActivityFailure.LOG_OUTPUT_TRUNCATED),
            interpretModuleActivityLog(snapshot(valid.copy(truncated = true)), request, 4321))
        assertEquals(ModuleActivityOutcome.Unavailable(ModuleActivityFailure.LOG_CAPTURE_FAILED),
            interpretModuleActivityLog(snapshot(valid.copy(exitCode = 1)), request, 4321))
        assertEquals(ModuleActivityOutcome.Unavailable(ModuleActivityFailure.RESULT_NOT_OBSERVED),
            interpretModuleActivityLog(snapshot(valid).copy(sessionLines = emptyList()), request, 4321))
    }

    @Test
    fun selectsLatestMatchingSummaryWithoutCombiningGenerations() {
        val wrong = event(tokenValue = "different")
        val observed = parseModuleActivitySummary(listOf(wrong, event()), request, 4321)
        assertEquals(99L, observed?.summary?.modelEvaluations)
    }

    @Test
    fun modelLocationEvidenceIsOptionalAndMalformedCannotInvalidateBaseSummary() {
        val fields = MutableList(ModelSurface.entries.size * ModelField.entries.size) { 0L }
        fields[ModelField.NETWORK_ACTIVITY.ordinal] = 4L
        val evidence = ModelLocationEvidence(List(ModelSurface.entries.size) { if (it == ModelSurface.HOME.ordinal) 4L else 0L }, fields)
        val encoded = requireNotNull(evidence.encode(6))
        fun parse(raw: String?) = requireNotNull(parseModuleActivitySummary(
            listOf(event(extra = raw?.let { mapOf(ModelLocationEvidence.FIELD to it) } ?: emptyMap())),
            request, 4321,
        )).summary
        assertEquals(evidence, parse(encoded).modelLocations)
        assertNull(parse(encoded + ",999").modelLocations)
        assertNull(parse(null).modelLocations)
        assertEquals(6L, parse("bad").modelChanges)
    }

    @Test
    fun optionalRedrawAndNativeFractionEvidenceRequiresCompleteCounters() {
        fun observed(extra: Map<String, String>) =
            requireNotNull(parseModuleActivitySummary(listOf(event(extra = extra)), request, 4321)).summary
        val sources = mapOf(
            "redrawSourceModel" to "4",
            "redrawSourceTint" to "2",
            "redrawSourceVisual" to "3",
            "redrawSourceViewport" to "2",
            redrawSourceOtherKey to "1",
            "redrawDirectTransition" to "5",
            "redrawVisibilityRevealed" to "1",
            "redrawVisibilityRedundant" to "8",
        )
        val native = mapOf(
            visibilityReceiptsKey to "12",
            visibilityPairsKey to "5",
            "ccNativeFractionReceipts" to "40",
            ccFullRangePairsKey to "4",
        )
        val result = observed(sources + native)
        assertEquals(4L, result.redrawEvidence?.model)
        assertEquals(8L, result.redrawEvidence?.redundantVisible)
        assertEquals(4L, result.ccExpansionEvidence?.fullRangeVisibleHiddenPairs)
        assertNull(observed(sources - redrawSourceOtherKey).redrawEvidence)
        assertNull(observed(sources + (redrawSourceOtherKey to "3")).redrawEvidence)
        assertNull(observed(native - visibilityPairsKey).ccExpansionEvidence)
        assertNull(observed(native + (ccFullRangePairsKey to "6")).ccExpansionEvidence)
        assertNull(observed(emptyMap()).redrawEvidence)
    }

    @Test
    fun optionalStateReceiptsRejectMalformedEvidenceWithoutDiscardingActivity() {
        val key = com.chaners.guiyuan.performance.StateReceiptEvidence.FIELD
        fun observed(raw: String?) = requireNotNull(parseModuleActivitySummary(
            listOf(event(extra = raw?.let { mapOf(key to it) } ?: emptyMap())), request, 4321,
        )).summary
        assertNull(observed(null).stateReceipts)
        assertNull(observed("1,2,0,0,0,0").stateReceipts)
        assertNull(observed("1,0,-1,0,0,0").stateReceipts)
        assertNull(observed("1,0,0,0,0").stateReceipts)
        assertEquals(99L, observed("bad").modelEvaluations)
        val evidence = requireNotNull(observed("4,1,2,2,0,0").stateReceipts)
        assertEquals(4L, evidence.battery.completed)
        assertEquals(1L, evidence.battery.published)
        assertEquals("4,1,2,2,0,0", evidence.encode())
    }

    @Test
    fun statePathEvidenceRequiresReceiptCountsWithoutLosingOtherData() {
        val receipts = com.chaners.guiyuan.performance.StateReceiptEvidence(
            com.chaners.guiyuan.performance.StateReceiptCount(4, 1),
            com.chaners.guiyuan.performance.StateReceiptCount(2, 2),
            com.chaners.guiyuan.performance.StateReceiptCount(0, 0),
        )
        val evidence = com.chaners.guiyuan.performance.StatePathTimingEvidence(
            listOf(1L, 3L, 2L, 0L, 0L, 0L).map(::statePathFixture),
        )
        val key = com.chaners.guiyuan.performance.StatePathTimingEvidence.FIELD
        val fields = mapOf("stateReceiptsV1" to requireNotNull(receipts.encode()), key to requireNotNull(evidence.encode(receipts)))
        fun observed(extra: Map<String, String>) =
            requireNotNull(parseModuleActivitySummary(listOf(event(extra = extra)), request, 4321)).summary
        assertEquals(evidence, observed(fields).statePathTiming)
        assertNull(observed(fields - "stateReceiptsV1").statePathTiming)
        assertNull(observed(fields + (key to "bad")).statePathTiming)
        assertEquals(receipts, observed(fields + (key to "bad")).stateReceipts)
        assertEquals(99L, observed(fields + (key to "bad")).modelEvaluations)
    }

    @Test
    fun slowCallsRequireBoundedWindowAndKnownPathWithoutDiscardingBaseCounters() {
        val key = "slowPathsV1"
        fun observed(raw: String) =
            requireNotNull(parseModuleActivitySummary(listOf(event(extra = mapOf(key to raw))), request, 4321)).summary
        val valid = observed("1,10300000000,0,500000,8000000,42")
        assertEquals(42, valid.slowPaths?.events?.single()?.linuxTid)
        assertEquals(8_000_000L, valid.slowPaths?.events?.single()?.durationNs)
        listOf("1,10300000000,99,500000,8000000,42",
            "1,10300000000,0,500000,3999999,42",
            "1,10300000000,0,999999999999,8000000,42",
            "1,10300000000,0,500000,8000000,0",
            "1,1,0,500000,8000000,42",
            "2,10300000000,0,500000,8000000,42").forEach { raw ->
            val invalid = observed(raw)
            assertNull(invalid.slowPaths)
            assertEquals(99L, invalid.modelEvaluations)
        }
    }

    @Test
    fun optionalVisibilityEvidenceNeverInventsCompletedCycles() {
        fun observed(extra: Map<String, String>) =
            requireNotNull(parseModuleActivitySummary(listOf(event(extra = extra)), request, 4321)).summary
        assertNull(observed(emptyMap()).ccVisibility)
        assertNull(observed(mapOf(visibilityReceiptsKey to "4")).ccVisibility)
        assertNull(observed(mapOf(visibilityReceiptsKey to "3", visibilityPairsKey to "2")).ccVisibility)
        assertNull(observed(mapOf(visibilityReceiptsKey to "0", visibilityPairsKey to "0")).ccVisibility)
        val valid = observed(mapOf(visibilityReceiptsKey to "12", visibilityPairsKey to "5"))
        assertEquals(5L, valid.ccVisibility?.visibleHiddenPairs)
        assertEquals(99L, valid.modelEvaluations)
    }
}
