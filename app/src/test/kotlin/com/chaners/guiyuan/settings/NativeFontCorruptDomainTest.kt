package com.chaners.guiyuan.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/** Corrupt persisted step domains cannot become authority for another font surface. */
class NativeFontCorruptDomainTest {
    @Test
    fun damagedDiscreteDomainCannotFallBackToAnUnrelatedStaleAxis() {
        val observedKey = "observed"
        val methodKey = "method"
        val stepsKey = "steps"
        val base = mapOf(
            observedKey to true,
            methodKey to "TYPEFACE",
            "min" to 200f, "default" to 400f, "max" to 800f,
        )
        assertEquals(
            NativeFontAxis.State.Variable(FontWeightAxis(200f, 400f, 800f)),
            NativeFontReportCodec.readReport(base, "").state,
        )
        for (corrupt in listOf("400,broken,700", "400,,700", "", null)) {
            val damaged = base + (stepsKey to corrupt)
            assertEquals(NativeFontAxis.State.Unavailable, NativeFontReportCodec.readReport(damaged, "").state)
            assertEquals(
                NativeFontAxis.State.Pending,
                NativeFontReportCodec.readReport(damaged + (observedKey to false), "").state,
            )
        }
        val requested = base + mapOf(stepsKey to "400,broken", "requested" to true)
        assertEquals(
            NativeFontAxis.State.Requested,
            NativeFontReportCodec.readReport(requested, "").state,
        )
    }
}
