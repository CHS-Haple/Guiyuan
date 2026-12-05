package com.chaners.guiyuan.system

import android.content.Intent
import android.os.PowerManager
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

    private fun event(action: String?) = PerformanceEnvironment.interruptionForEvent(action, 1, 1)
}
