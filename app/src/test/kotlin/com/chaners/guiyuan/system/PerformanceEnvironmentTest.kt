package com.chaners.guiyuan.system

import android.content.Intent
import android.os.PowerManager
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceEnvironmentTest {
    @Test
    fun mapsOnlyRelevantEventsToInterruption() {
        assertEquals(PerformanceInterruption.SCREEN_NONINTERACTIVE, event(Intent.ACTION_SCREEN_OFF))
        assertEquals(PerformanceInterruption.CHARGING_CHANGED, event(Intent.ACTION_POWER_CONNECTED))
        assertEquals(PerformanceInterruption.CHARGING_CHANGED, event(Intent.ACTION_POWER_DISCONNECTED))
        assertEquals(PerformanceInterruption.POWER_MODE_CHANGED, event(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        assertNull(event(Intent.ACTION_CONFIGURATION_CHANGED))
        assertEquals(
            PerformanceInterruption.ORIENTATION_CHANGED,
            PerformanceEnvironment.interruptionForEvent(Intent.ACTION_CONFIGURATION_CHANGED, 1, 2),
        )
        assertNull(event(Intent.ACTION_SCREEN_ON))
        assertNull(event(null))
    }

    @Test
    fun displayRefreshConversionRejectsInvalidRates() {
        assertEquals(120_000, PerformanceEnvironment.refreshMilliHz(120f))
        assertEquals(59_940, PerformanceEnvironment.refreshMilliHz(59.94f))
        assertNull(PerformanceEnvironment.refreshMilliHz(Float.NaN))
        assertNull(PerformanceEnvironment.refreshMilliHz(Float.POSITIVE_INFINITY))
        assertNull(PerformanceEnvironment.refreshMilliHz(0f))
        assertNull(PerformanceEnvironment.refreshMilliHz(-60f))
    }

    @Test
    fun legacyConditionsDecodeWithoutInventedRefreshRate() {
        val legacy = Json.decodeFromString<PerformanceConditions>(
            """{"plugged":0,"temperatureTenths":300,"thermalStatus":0,"powerSave":false,"orientation":1,"brightness":100,"brightnessMode":0}""",
        )
        assertEquals(300, legacy.temperatureTenths)
        assertNull(legacy.displayModeRefreshMilliHz)
    }

    private fun event(action: String?) = PerformanceEnvironment.interruptionForEvent(action, 1, 1)
}
