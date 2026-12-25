package com.chaners.guiyuan.ui.screens

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.chaners.guiyuan.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class DiagnosticsVisualSummaryTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun fontChangeNamesAndEndpointsAreVisible() {
        val entry = diagTestStructuredEvent("visualSettings.changed", mapOf(
            "setting" to "fontFamily", "previousValue" to "SYSTEM", "finalValue" to "SANS",
        ))
        val summary = logSummary(context, entry)
        assertTrue(summary.contains(context.getString(R.string.font_family_title)))
        assertTrue(summary.contains(context.getString(R.string.font_family_system)))
        assertTrue(summary.contains(context.getString(R.string.font_family_sans)))
    }

    @Test
    fun multipleSettingsKeepBothChanges() {
        val entry = diagTestStructuredEvent("visualSettings.changed", mapOf(
            "change.fontFamily" to "SANS → SERIF", "change.showChargingIcon" to "true → false",
        ))
        val summary = logSummary(context, entry)
        assertTrue(summary.contains(context.getString(R.string.font_family_serif)))
        assertTrue(summary.contains(context.getString(R.string.battery_charging_icon)))
        assertTrue(summary.contains(context.getString(R.string.diagnostics_log_switch_off)))
    }
}
