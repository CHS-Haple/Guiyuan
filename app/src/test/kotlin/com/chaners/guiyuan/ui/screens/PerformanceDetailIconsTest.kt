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
}
