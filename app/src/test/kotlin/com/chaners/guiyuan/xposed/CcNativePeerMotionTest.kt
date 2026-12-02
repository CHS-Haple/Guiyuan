package com.chaners.guiyuan.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CcNativePeerMotionTest {
    @Test
    fun nativePeerTravelIsSharedByMotionAndDiagnostics() {
        val travel = CcTransitionSpatialPolicy.nativePeerTravelX(3f, -47f, 975f, 900f, 0.5f)
        assertEquals(-200f, travel!!, 0.001f)
        assertEquals(-197f, CcTransitionSpatialPolicy.nativePeerTranslationX(3f, travel, 1f)!!, 0.001f)
        assertEquals(3f, CcTransitionSpatialPolicy.nativePeerTranslationX(3f, travel, 0f)!!, 0.001f)
        assertNull(CcTransitionSpatialPolicy.nativePeerTranslationX(Float.MAX_VALUE, Float.MAX_VALUE, 1f))
    }

    @Test
    fun nativePeerMotionReachesFinalWithoutChangingMeasuredRowOrDrifting() {
        val first = CcTransitionSpatialPolicy.nativePeerTravelX(
            baselineX = 0f, appliedX = 0f,
            fakePeerRootX = 1100f, finalPeerRootX = 925f,
            localToRootScaleX = 1f,
        )?.let { CcTransitionSpatialPolicy.nativePeerTranslationX(0f, it, 0.6f) }
        assertEquals(-105f, first!!, 0.001f)
        val held = CcTransitionSpatialPolicy.nativePeerTravelX(
            baselineX = 0f, appliedX = first,
            fakePeerRootX = 995f, finalPeerRootX = 925f,
            localToRootScaleX = 1f,
        )?.let { CcTransitionSpatialPolicy.nativePeerTranslationX(0f, it, 0.6f) }
        assertEquals(first, held!!, 0.001f)
        val reverse = CcTransitionSpatialPolicy.nativePeerTravelX(
            baselineX = 0f, appliedX = first,
            fakePeerRootX = 995f, finalPeerRootX = 925f,
            localToRootScaleX = 1f,
        )?.let { CcTransitionSpatialPolicy.nativePeerTranslationX(0f, it, 0.2f) }
        assertEquals(-35f, reverse!!, 0.001f)
        val endpoint = CcTransitionSpatialPolicy.nativePeerTravelX(
            baselineX = 0f, appliedX = reverse,
            fakePeerRootX = 1065f, finalPeerRootX = 925f,
            localToRootScaleX = 1f,
        )?.let { CcTransitionSpatialPolicy.nativePeerTranslationX(0f, it, 1f) }
        assertEquals(-175f, endpoint!!, 0.001f)
        assertEquals(
            0f,
            CcTransitionSpatialPolicy.nativePeerTravelX(
                baselineX = 0f, appliedX = first,
                fakePeerRootX = 995f, finalPeerRootX = 925f,
                localToRootScaleX = 1f,
            )?.let { CcTransitionSpatialPolicy.nativePeerTranslationX(0f, it, 0f) }!!,
            0.001f,
        )
    }

    @Test
    fun nativePeerMotionHonorsLocalScaleAndBaseline() {
        assertEquals(
            -147f,
            CcTransitionSpatialPolicy.nativePeerTravelX(
                baselineX = 3f, appliedX = -47f,
                fakePeerRootX = 975f, finalPeerRootX = 900f,
                localToRootScaleX = 0.5f,
            )?.let { CcTransitionSpatialPolicy.nativePeerTranslationX(3f, it, 0.75f) }!!,
            0.001f,
        )
        assertEquals(
            -15f,
            CcTransitionSpatialPolicy.nativePeerTravelX(
                baselineX = 0f, appliedX = -10f,
                fakePeerRootX = 1020f, finalPeerRootX = 1060f,
                localToRootScaleX = -2f,
            )?.let { CcTransitionSpatialPolicy.nativePeerTranslationX(0f, it, 0.5f) }!!,
            0.001f,
        )
    }

    @Test
    fun nativePeerMotionRejectsInvalidTravelAndScale() {
        assertNull(
            CcTransitionSpatialPolicy.nativePeerTravelX(
                baselineX = 0f, appliedX = 0f,
                fakePeerRootX = -Float.MAX_VALUE,
                finalPeerRootX = Float.MAX_VALUE,
                localToRootScaleX = 1f,
            )?.let { CcTransitionSpatialPolicy.nativePeerTranslationX(0f, it, 0.5f) },
        )
        assertNull(
            CcTransitionSpatialPolicy.nativePeerTravelX(
                baselineX = 0f, appliedX = 0f,
                fakePeerRootX = 1100f, finalPeerRootX = 925f,
                localToRootScaleX = 0f,
            )?.let { CcTransitionSpatialPolicy.nativePeerTranslationX(0f, it, 0.5f) },
        )
    }

    @Test
    fun nativePeerMotionRejectsEachNonFiniteGeometryInput() {
        for (invalid in floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            for (index in 0..4) {
                val inputs = floatArrayOf(0f, 0f, 1100f, 925f, 1f)
                inputs[index] = invalid
                assertNull(
                    CcTransitionSpatialPolicy.nativePeerTravelX(
                        baselineX = inputs[0], appliedX = inputs[1],
                        fakePeerRootX = inputs[2], finalPeerRootX = inputs[3],
                        localToRootScaleX = inputs[4],
                    )?.let { CcTransitionSpatialPolicy.nativePeerTranslationX(inputs[0], it, 0.5f) },
                )
            }
        }
    }

}
