package com.chaners.guiyuan.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class AboutHeroLayoutTest {
    @Test
    fun measuredHeroCollapsesVersionNameAndMarkInOrder() {
        val layout = AboutHeroLayout().apply {
            spacerBottom = 400f
            versionBottom = 320f
            nameBottom = 280f
            iconBottom = 200f
        }
        val expected = listOf(
            0 to Triple(0f, 0f, 0f),
            40 to Triple(0f, 0f, 0f),
            60 to Triple(0.5f, 0f, 0f),
            80 to Triple(1f, 0f, 0f),
            100 to Triple(1f, 0.5f, 0f),
            120 to Triple(1f, 1f, 0f),
            160 to Triple(1f, 1f, 0.5f),
            200 to Triple(1f, 1f, 1f),
            500 to Triple(1f, 1f, 1f),
        )
        for ((offset, collapse) in expected) {
            assertEquals(collapse, layout.collapse(index = 0, offsetPx = offset))
        }
    }

    @Test
    fun missingOrInvertedMeasurementsDoNotLeaveHeroOpaqueDuringScroll() {
        val layout = AboutHeroLayout()
        val expanded = Triple(0f, 0f, 0f)
        val collapsed = Triple(1f, 1f, 1f)
        assertEquals(expanded, layout.collapse(0, 0))
        assertEquals(collapsed, layout.collapse(0, 1))
        layout.spacerBottom = 400f
        layout.versionBottom = 320f
        layout.nameBottom = 340f
        layout.iconBottom = 200f
        assertEquals(expanded, layout.collapse(0, 0))
        assertEquals(collapsed, layout.collapse(0, 1))
        assertEquals(collapsed, layout.collapse(1, 0))
    }
}
