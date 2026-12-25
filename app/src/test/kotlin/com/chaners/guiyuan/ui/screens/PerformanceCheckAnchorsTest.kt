package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PerformanceCheckAnchorsTest {
    @Test
    fun allPreparationRowsHaveIndependentPopupAnchors() {
        val root = Any()
        val module = Any()
        val conditions = Any()
        val anchors = performanceCheckAnchors(root, module, conditions)

        assertEquals(3, anchors.size)
        assertSame(root, anchors[R.drawable.ic_material_symbol_admin_panel_settings])
        assertSame(module, anchors[R.drawable.ic_material_symbol_extension])
        assertSame(conditions, anchors[R.drawable.ic_material_symbol_fact_check])
    }
}
