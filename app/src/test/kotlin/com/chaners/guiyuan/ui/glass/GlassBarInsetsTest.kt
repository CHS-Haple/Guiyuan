package com.chaners.guiyuan.ui.glass

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.ui.canPlaceGlassRail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults

class GlassBarInsetsTest {
    @Test
    fun emptySafeAreaUsesNativeMinimums() {
        val density = Density(1f)
        val safe = WindowInsets(0, 0, 0, 0)
        val bar = safe.glassBarInsets()
        val rail = safe.glassRailInsets()
        with(density) {
            assertEquals(GlassNavigationRailDefaults.MinTopInset.roundToPx(), bar.getTop(this))
            assertEquals(bar.getTop(this), rail.getTop(this))
            assertEquals(0, bar.getBottom(this))
            assertEquals(GlassNavigationRailDefaults.Margin.roundToPx(), rail.getBottom(this))
        }
    }

    @Test
    fun insetsFromSameEdgeAreNotAdded() {
        val density = Density(2f)
        val safe = WindowInsets(36, 68, 48, 96)
        val rail = safe.glassRailInsets()
        assertEquals(68, rail.getTop(density))
        assertEquals(96, rail.getBottom(density))
        assertEquals(36, rail.getLeft(density, LayoutDirection.Ltr))
        assertEquals(48, rail.getRight(density, LayoutDirection.Ltr))
    }

    @Test
    fun admissionIncludesTheActualMinimumSafeArea() {
        val density = Density(1f)
        val rail = WindowInsets(0, 0, 0, 0).glassRailInsets()
        val inset = with(density) { (rail.getTop(this) + rail.getBottom(this)).toDp() }
        assertFalse(canPlaceGlassRail(DpSize(700.dp, 320.dp + inset - 1.dp), 0.dp, 0.dp, inset))
        assertTrue(canPlaceGlassRail(DpSize(700.dp, 320.dp + inset), 0.dp, 0.dp, inset))
    }
}
