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
        assertNull(decoded.statePathTiming)
        assertNull(decoded.slowPaths)
        assertNull(decoded.modelTiming)
        assertNull(decoded.modelLocations)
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
            modelLocations = ModelLocationEvidence(
                List(ModelSurface.entries.size) { if (it == ModelSurface.HOME.ordinal) 1L else 0L },
                List(ModelSurface.entries.size * ModelField.entries.size) {
                    if (it == ModelField.BATTERY.ordinal) 1L else 0L
                },
            ),
            ccExpansionEvidence = CcExpansionEvidence(80, 4),
            modelTiming = ActivityPathTiming(4L, 13_500_000L, 8_000_000L, listOf(1L, 1L, 1L, 1L)),
            stateReceipts = StateReceiptEvidence(StateReceiptCount(4, 1), StateReceiptCount(2, 2), StateReceiptCount(0, 0)),
            statePathTiming = StatePathTimingEvidence(listOf(
                statePathFixture(1), statePathFixture(3), statePathFixture(2),
                statePathFixture(0), statePathFixture(0), statePathFixture(0),
            )),
            slowPaths = SlowPathEvidence(1, 1_000_000_000L, listOf(SlowPathEvent(SlowPath.MODEL, 500L, 8_000_000L, 42))),
        )
        assertEquals(true, current.modelLocations?.valid(current.modelChanges))
        assertEquals(current, Json.decodeFromString<ActivitySummary>(Json.encodeToString(current)))
    }
}

internal fun statePathFixture(count: Long): StatePathTiming = StatePathTiming(
    ActivityPathTiming(count, count * 1_000L, if (count > 0L) 1_000L else 0L, listOf(count, 0L, 0L, 0L)),
    if (count > 0L) 500L else null, if (count > 0L) 7L else null,
)
