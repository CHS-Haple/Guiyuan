package com.chaners.guiyuan.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParticipantVisualSnapshotAlphaTest {
    @Test
    fun alphaWeightedCenterTracksInkMassInsteadOfEnvelopeMidpoint() {
        val center =
            ParticipantPixelGeometry.resolveAlphaWeightedCenter(
                pixels =
                    intArrayOf(
                        0xff000000.toInt(),
                        0x40000000,
                        0x00000000,
                    ),
                width = 1,
                height = 3,
            )

        requireNotNull(center)
        assertEquals(0.5f, center.x, 0.0001f)
        assertTrue(center.y < 1f / 3f)
        assertEquals(0.23354232f, center.y, 0.0001f)
    }

    @Test
    fun alphaWeightedCenterRejectsFullyTransparentInput() {
        val center =
            ParticipantPixelGeometry.resolveAlphaWeightedCenter(
                pixels = IntArray(4),
                width = 2,
                height = 2,
            )

        assertNull(center)
    }

    @Test
    fun lowAlphaNoiseDoesNotShiftNativeInkCenter() {
        val center = requireNotNull(
            ParticipantPixelGeometry.resolveAlphaWeightedCenter(
                pixels = intArrayOf(0x08000000, 0xff000000.toInt(), 0x08000000, 0x08000000),
                width = 2,
                height = 2,
            ),
        )
        assertEquals(0.75f, center.x, 0.0001f)
        assertEquals(0.25f, center.y, 0.0001f)
        assertNull(ParticipantPixelGeometry.resolveAlphaWeightedCenter(IntArray(4) { 0x08000000 }, 2, 2))
    }

    @Test
    fun invalidBitmapDimensionsFailWithoutReadingBeyondPixelBuffer() {
        val pixel = intArrayOf(0xff000000.toInt())
        assertNull(ParticipantPixelGeometry.resolveAlphaWeightedCenter(pixel, 0, 1))
        assertNull(ParticipantPixelGeometry.resolveAlphaWeightedCenter(pixel, 1, -1))
        assertNull(ParticipantPixelGeometry.resolveAlphaWeightedCenter(pixel, 2, 2))
        assertNull(ParticipantPixelGeometry.resolveAlphaWeightedCenter(pixel, Int.MAX_VALUE, Int.MAX_VALUE))
    }
}
