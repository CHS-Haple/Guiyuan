package com.chaners.guiyuan.performance

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityPathTimingTest {
    @Test
    fun oldOrMalformedOptionalTimingIsUnavailable() {
        val prefix = "model"
        val maxKey = "modelTimingMaxNs"
        assertNull(parseActivityPathTiming(emptyMap(), prefix, 3L))
        val values = mapOf("modelTimingSamples" to "2", "modelTimingTotalNs" to "120", maxKey to "80")
        val timing = requireNotNull(parseActivityPathTiming(values, prefix, 3L))
        assertEquals(60.0, requireNotNull(timing.meanNs), 0.0)
        assertNull(parseActivityPathTiming(values, prefix, 1L))
        assertNull(parseActivityPathTiming(values + (maxKey to "30"), prefix, 3L))
    }

    @Test
    fun optionalBandsRejectImpossibleValuesWithoutDiscardingAggregate() {
        val prefix = "model"
        val key = "modelTimingBandsV1"
        val fields = mapOf("modelTimingSamples" to "4", "modelTimingTotalNs" to "13500000", "modelTimingMaxNs" to "8000000")
        fun parse(raw: String) = requireNotNull(parseActivityPathTiming(fields + (key to raw), prefix, 4L))
        assertEquals(listOf(1L, 1L, 1L, 1L), parse("1,1,1,1").verifiedBands())
        listOf("1,1,1", "-1,2,2,1", "0,0,0,4", "4,0,0,0", "9223372036854775807,1,1,1").forEach { raw ->
            val aggregate = parse(raw)
            assertEquals(4L, aggregate.samples)
            assertNull(aggregate.verifiedBands())
        }
        assertNull(requireNotNull(parseActivityPathTiming(fields, prefix, 4L)).verifiedBands())
    }

    @Test
    fun legacySerializedTimingKeepsDistributionUnavailable() {
        val timing = Json.decodeFromString<ActivityPathTiming>("""{"samples":2,"totalNs":120,"maxNs":80}""")
        assertEquals(2L, timing.samples)
        assertNull(timing.verifiedBands())
    }

    @Test
    fun noCompletedOperationsIsNotMissingEvidence() {
        val timing = ActivityPathTiming(0L, 0L, 0L)
        assertTrue(timing.valid())
        assertNull(timing.meanNs)
    }
}
