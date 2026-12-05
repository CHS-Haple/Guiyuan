package com.chaners.guiyuan.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityPathTimingTest {
    @Test
    fun oldOrMalformedOptionalTimingIsUnavailable() {
        assertNull(parseActivityPathTiming(emptyMap(), "model", 3L))
        val values = mapOf("modelTimingSamples" to "2", "modelTimingTotalNs" to "120", "modelTimingMaxNs" to "80")
        val timing = requireNotNull(parseActivityPathTiming(values, "model", 3L))
        assertEquals(60.0, requireNotNull(timing.meanNs), 0.0)
        assertNull(parseActivityPathTiming(values, "model", 1L))
        assertNull(parseActivityPathTiming(values + ("modelTimingMaxNs" to "30"), "model", 3L))
    }

    @Test
    fun noCompletedOperationsIsNotMissingEvidence() {
        val timing = ActivityPathTiming(0L, 0L, 0L)
        assertTrue(timing.valid())
        assertNull(timing.meanNs)
    }
}
