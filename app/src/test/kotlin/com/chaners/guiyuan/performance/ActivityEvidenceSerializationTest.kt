package com.chaners.guiyuan.performance

import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActivityEvidenceSerializationTest {
    @Test
    fun b2047SummaryWithoutNewOptionalEvidenceStillDecodes() {
        val historical = """
            {
              "token":"123e4567-e89b-42d3-a456-426614174000",
              "observedFromElapsedMs":1000,
              "observedUntilElapsedMs":31000,
              "modelEvaluations":4,
              "modelChanges":2,
              "redrawRequests":1,
              "completedDraws":3,
              "ccVisibility":{"receipts":10,"visibleHiddenPairs":5}
            }
        """.trimIndent()
        val decoded = Json.decodeFromString<ActivitySummary>(historical)
        assertEquals(5L, decoded.ccVisibility?.visibleHiddenPairs)
        assertNull(decoded.redrawEvidence)
        assertNull(decoded.ccExpansionEvidence)
        assertNull(decoded.stateReceipts)
        assertNull(decoded.modelTiming)
    }

    @Test
    fun newEvidenceRoundTripsWithoutChangingHistoricalCounterFields() {
        val current = ActivitySummary(
            token = "123e4567-e89b-42d3-a456-426614174000",
            observedFromElapsedMs = 1000L,
            observedUntilElapsedMs = 31000L,
            modelEvaluations = 9L,
            modelChanges = 1L,
            redrawRequests = 2L,
            completedDraws = 4L,
            ccVisibility = CcVisibilityEvidence(12, 5),
            redrawEvidence = RedrawOriginEvidence(1, 0, 0, 1, 0, 3, 2, 6),
            ccExpansionEvidence = CcExpansionEvidence(80, 4),
            modelTiming = ActivityPathTiming(4L, 13_500_000L, 8_000_000L, listOf(1L, 1L, 1L, 1L)),
            stateReceipts = StateReceiptEvidence(StateReceiptCount(4, 1), StateReceiptCount(2, 2), StateReceiptCount(0, 0)),
        )
        assertEquals(current, Json.decodeFromString<ActivitySummary>(Json.encodeToString(current)))
    }
}
