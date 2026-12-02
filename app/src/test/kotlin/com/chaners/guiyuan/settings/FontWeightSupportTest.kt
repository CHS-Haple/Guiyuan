package com.chaners.guiyuan.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FontWeightSupportTest {
    @Test
    fun matchingRequestsAreClampedWithoutSnappingToSampledWeights() {
        val support = FontWeightSupport.Requested
        assertEquals(100..1000, support.range)
        assertEquals(100, support.resolve(1))
        assertEquals(517, support.resolve(517))
        assertEquals(1000, support.resolve(1001))
        assertEquals(NativeFontAxis.State.Requested,
            NativeFontAxisPolicy.state(true, null, requested = true, method = FontWeightMode.TYPEFACE))
        assertEquals(NativeFontAxis.State.Unavailable,
            NativeFontAxisPolicy.state(true, null, requested = true, method = FontWeightMode.OVERRIDE))
        assertEquals(NativeFontAxis.State.Pending,
            NativeFontAxisPolicy.state(false, null, requested = true, method = FontWeightMode.TYPEFACE))
    }

    @Test
    fun continuousRangeUsesOnlyWholeSupportedWeights() {
        val support = FontWeightSupport.continuous(FontWeightAxis(250.2f, 400f, 749.8f))!!
        assertEquals(251..749, support.range)
        assertEquals(251, support.resolve(1))
        assertEquals(517, support.resolve(517))
        assertEquals(749, support.resolve(1000))
        assertNull(FontWeightSupport.continuous(FontWeightAxis(400.2f, 400.5f, 400.8f)))
        assertNull(FontWeightSupport.continuous(FontWeightAxis(400f, 400.5f, 400.8f)))
        assertEquals(400..401, FontWeightSupport.continuous(FontWeightAxis(400f, 400.5f, 401f))!!.range)
    }

    @Test
    fun discreteResolutionKeepsTwoRealWeightsAndDeterministicTies() {
        val support = FontWeightSupport.discrete(listOf(700, 400, 700))!!
        assertEquals(listOf(400, 700), support.weights)
        assertEquals(400, support.resolve(550))
        assertEquals(700, support.resolve(551))
        assertEquals(400, support.resolve(100))
        assertEquals(700, support.resolve(1000))
        assertNull(FontWeightSupport.discrete(listOf(400, 400)))
        assertNull(FontWeightSupport.discrete(listOf(400, 1001)))
    }

    @Test
    fun reportsDistinguishDiscreteCapabilityFromMissingAndPending() {
        val axis = FontWeightAxis(100f, 400f, 900f)
        assertEquals(NativeFontAxis.State.Pending, NativeFontAxisPolicy.state(false, axis, listOf(400, 700)))
        assertEquals(NativeFontAxis.State.Discrete(listOf(400, 700)),
            NativeFontAxisPolicy.state(true, null, listOf(700, 400, 700)))
        assertEquals(NativeFontAxis.State.Unavailable,
            NativeFontAxisPolicy.state(true, null, listOf(400)))
        assertEquals(NativeFontAxis.State.Unavailable,
            NativeFontAxisPolicy.state(true, FontWeightAxis(400.2f, 400.5f, 400.8f)))
        assertEquals(FontWeightMode.AUTO, FontWeightMode.fromStored("unknown"))
        assertEquals(FontWeightMode.TYPEFACE, FontWeightMode.fromStored("TYPEFACE"))
    }
}
