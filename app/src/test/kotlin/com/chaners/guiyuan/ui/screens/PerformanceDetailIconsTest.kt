package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PerformanceDetailIconsTest {
    @Test
    fun identityAndMetricSymbolsAreSemanticallyDistinct() {
        assertNotEquals(
            performanceDetailIcon(R.string.performance_details_started),
            performanceDetailIcon(R.string.performance_details_ended),
        )
        assertNotEquals(
            performanceDetailIcon(R.string.performance_cpu_equivalent),
            performanceDetailIcon(R.string.performance_rss),
        )
        assertEquals(R.drawable.ic_material_symbol_device_thermostat,
            performanceDetailIcon(R.string.performance_battery_temperature))
        assertEquals(R.drawable.ic_material_symbol_smartphone,
            performanceDetailIcon(R.string.device_name_label))
    }

    @Test
    fun extendedEvidenceRowsReuseExistingSemanticSymbols() {
        assertEquals(R.drawable.ic_material_symbol_swipe,
            performanceDetailIcon(R.string.performance_cc_visibility))
        assertEquals(R.drawable.ic_material_symbol_open_in_full,
            performanceDetailIcon(R.string.performance_cc_native_fraction))
        assertEquals(performanceDetailIcon(R.string.performance_activity_redraws),
            performanceDetailIcon(R.string.performance_redraw_sources))
        assertEquals(performanceDetailIcon(R.string.performance_activity_redraws),
            performanceDetailIcon(R.string.performance_redraw_direct))
        assertEquals(R.drawable.ic_material_symbol_display_settings,
            performanceDetailIcon(R.string.performance_display_mode_refresh))
        assertEquals(R.drawable.ic_material_symbol_swap_horiz,
            performanceDetailIcon(R.string.performance_state_receipts))
        assertEquals(R.drawable.ic_material_symbol_timer,
            performanceDetailIcon(R.string.performance_state_path_timing))
        assertEquals(R.drawable.ic_material_symbol_speed,
            performanceDetailIcon(R.string.performance_slow_paths))
        assertEquals(R.drawable.ic_material_symbol_history,
            performanceDetailIcon(R.string.performance_lifecycle_stages))
        assertEquals(R.drawable.ic_material_symbol_file_open,
            performanceDetailIcon(R.string.performance_trace_result))
        assertEquals(R.drawable.ic_material_symbol_stop_circle,
            performanceDetailIcon(R.string.performance_completion_mode))
        assertEquals(R.drawable.ic_material_symbol_tag,
            performanceDetailIcon(R.string.performance_activity_runtime))
        assertEquals(R.drawable.ic_material_symbol_speed,
            performanceDetailIcon(R.string.performance_cpu_equivalent))
    }

    @Test
    fun timingAndCountOfEachModulePathKeepTheirSemanticFamily() {
        assertEquals(
            performanceDetailIcon(R.string.performance_activity_evaluations),
            performanceDetailIcon(R.string.performance_model_timing),
        )
        assertEquals(
            performanceDetailIcon(R.string.performance_activity_draws),
            performanceDetailIcon(R.string.performance_draw_timing),
        )
        assertNotEquals(
            performanceDetailIcon(R.string.performance_activity_redraws),
            performanceDetailIcon(R.string.performance_activity_draws),
        )
    }

    @Test
    fun moduleFindingRowsUseExistingSemanticIcons() {
        assertEquals(R.drawable.ic_material_symbol_warning,
            performanceDetailIcon(R.string.performance_findings_unavailable))
        assertEquals(performanceDetailIcon(R.string.performance_activity_redraws),
            performanceDetailIcon(R.string.performance_avoided_visibility))
    }

    @Test
    fun measuredZeroAndAbsentTimingRemainDistinct() {
        assertEquals(null, measuredTimingTotal(com.chaners.guiyuan.performance.ActivityPathTiming(0L, 0L, 0L)))
        assertEquals(0.0, measuredTimingTotal(com.chaners.guiyuan.performance.ActivityPathTiming(1L, 0L, 0L)))
        assertEquals(4270.0, measuredTimingTotal(com.chaners.guiyuan.performance.ActivityPathTiming(1L, 4270L, 4270L)))
    }
}
