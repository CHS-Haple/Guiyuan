package com.chaners.guiyuan.xposed.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiStandardPlacementTest {
    @Test
    fun nativeAnchorMovesWithTheDrawableAndSizeOnlyChangesText() {
        val native = requireNotNull(WifiStandardPlacement.fromNativeViewport(
            WifiStandardPlacement.Viewport(10f, 20f, 40f, 40f), 43f, 50f, 12f,
        ))
        val original = native.inViewport(10f, 20f, 40f, 40f, 1f)
        assertEquals(43f, original.centerX, 0.001f)
        assertEquals(50f, original.centerY, 0.001f)
        assertEquals(12f, original.textSize, 0.001f)
        val scaled = native.inViewport(100f, 200f, 20f, 20f, 1.25f)
        assertEquals(116.5f, scaled.centerX, 0.001f)
        assertEquals(215f, scaled.centerY, 0.001f)
        assertEquals(7.5f, scaled.textSize, 0.001f)
    }

    @Test
    fun unresolvedNativeGeometryDoesNotProduceAStandardLayout() {
        assertNull(WifiStandardPlacement.fromNativeViewport(WifiStandardPlacement.Viewport(0f, 0f, 0f, 40f), 20f, 30f, 12f))
        assertNull(WifiStandardPlacement.fromNativeViewport(WifiStandardPlacement.Viewport(0f, 0f, 40f, 40f), 20f, 30f, Float.NaN))
        assertNull(WifiStandardPlacement.fromNativeViewport(WifiStandardPlacement.Viewport(0f, 0f, 40f, 40f), 200f, 30f, 12f))
        assertNull(WifiStandardPlacement.fromNativeViewport(WifiStandardPlacement.Viewport(Float.NaN, 0f, 40f, 40f), 20f, 30f, 12f))
        assertNull(WifiStandardPlacement.fromNativeViewport(WifiStandardPlacement.Viewport(0f, 0f, 40f, 40f), 20f, Float.POSITIVE_INFINITY, 12f))
        assertNull(WifiStandardPlacement.fromNativeViewport(WifiStandardPlacement.Viewport(0f, 0f, Float.POSITIVE_INFINITY, 40f), 20f, 30f, 12f))
    }
}
