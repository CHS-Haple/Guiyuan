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
        assertEquals(R.drawable.ic_material_symbol_visibility,
            performanceDetailIcon(R.string.performance_cc_visibility))
        assertEquals(R.drawable.ic_material_symbol_view_quilt,
            performanceDetailIcon(R.string.performance_model_locations))
        assertEquals(R.drawable.ic_material_symbol_open_in_full,
            performanceDetailIcon(R.string.performance_cc_native_fraction))
        assertEquals(performanceDetailIcon(R.string.performance_activity_redraws),
            performanceDetailIcon(R.string.performance_redraw_sources))
        assertEquals(performanceDetailIcon(R.string.performance_activity_redraws),
            performanceDetailIcon(R.string.performance_redraw_direct))
        assertEquals(R.drawable.ic_material_symbol_display_settings,
            performanceDetailIcon(R.string.performance_display_mode_refresh))
        assertEquals(R.drawable.ic_material_symbol_conversion_path,
            performanceDetailIcon(R.string.performance_state_receipts))
        assertEquals(R.drawable.ic_material_symbol_timer,
            performanceDetailIcon(R.string.performance_state_path_timing))
        assertEquals(R.drawable.ic_material_symbol_timer,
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
        assertEquals(R.drawable.ic_material_symbol_view_quilt,
            performanceDetailIcon(R.string.performance_render_boundaries))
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
    fun diagnosticCategoriesAndEnvironmentUseSpecificSymbols() {
        assertEquals(R.drawable.ic_material_symbol_electrical_services,
            performanceDetailIcon(R.string.performance_env_charging))
        assertEquals(R.drawable.ic_material_symbol_battery_saver,
            performanceDetailIcon(R.string.performance_env_power_save))
        assertEquals(R.drawable.ic_material_symbol_screen_rotation,
            performanceDetailIcon(R.string.performance_env_orientation))
        assertEquals(R.drawable.ic_material_symbol_monitoring,
            performanceDetailIcon(R.string.performance_cpu_title))
        assertEquals(R.drawable.ic_material_symbol_playlist_play,
            performanceDetailIcon(R.string.performance_category_dispatch))
        assertEquals(performanceDetailIcon(R.string.performance_category_dispatch),
            performanceDetailIcon(R.string.performance_dispatch_operations))
        assertNotEquals(performanceDetailIcon(R.string.performance_category_dispatch),
            performanceDetailIcon(R.string.performance_group_state))
        assertEquals(R.drawable.ic_material_symbol_view_timeline,
            performanceDetailIcon(R.string.performance_threads))
        assertEquals(R.drawable.ic_material_symbol_query_stats,
            performanceDetailIcon(R.string.performance_system_trace))
        assertEquals(R.drawable.ic_material_symbol_cycle,
            performanceDetailIcon(R.string.performance_group_lifecycle))
    }

    @Test
    fun moduleFindingRowsUseExistingSemanticIcons() {
        assertEquals(R.drawable.ic_material_symbol_warning,
            performanceDetailIcon(R.string.performance_findings_unavailable))
        assertEquals(performanceDetailIcon(R.string.performance_activity_redraws),
            performanceDetailIcon(R.string.performance_avoided_visibility))
    }

}
