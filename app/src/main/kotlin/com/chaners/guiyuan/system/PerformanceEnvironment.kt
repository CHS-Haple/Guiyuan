package com.chaners.guiyuan.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.view.Display
import android.os.PowerManager
import android.os.BatteryManager
import android.provider.Settings
import kotlin.math.roundToInt

/** Read-only configuration and a finite, main-thread screen-state observation. */
internal object PerformanceEnvironment {
    fun screenOffTimeoutMs(context: Context): Long? = runCatching {
        Settings.System.getLong(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, -1L)
    }.getOrNull()?.takeIf { it > 0L }

    fun isInteractive(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isInteractive == true

    fun snapshot(context: Context): PerformanceConditions {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val power = context.getSystemService(PowerManager::class.java)
        return PerformanceConditions(
            plugged = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)?.takeIf { it >= 0 },
            temperatureTenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?.takeIf { it != Int.MIN_VALUE },
            thermalStatus = power?.currentThermalStatus,
            powerSave = power?.isPowerSaveMode,
            orientation = context.resources.configuration.orientation,
            brightness = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1).takeIf { it >= 0 },
            brightnessMode = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1).takeIf { it >= 0 },
            displayModeRefreshMilliHz = displayModeRefreshMilliHz(context),
        )
    }

    private fun displayModeRefreshMilliHz(context: Context): Int? = try {
        context.getSystemService(DisplayManager::class.java)
            ?.getDisplay(Display.DEFAULT_DISPLAY)?.mode?.refreshRate?.let(::refreshMilliHz)
    } catch (_: RuntimeException) {
        null
    }

    // Nominal display mode, not instantaneous refresh cadence or presented frames.
    internal fun refreshMilliHz(hz: Float): Int? =
        (hz.toDouble() * 1000.0).takeIf { it in 1.0..Int.MAX_VALUE.toDouble() }?.roundToInt()

    /** Protected broadcasts only. No receiver is registered outside the bounded session. */
    fun observeInterruptions(context: Context, onInterrupt: (PerformanceInterruption) -> Unit): AutoCloseable {
        val initialOrientation = context.resources.configuration.orientation
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
        }
        var active = true
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!active) return
                val reason = interruptionForEvent(intent.action, initialOrientation, context.resources.configuration.orientation)
                if (reason != null) onInterrupt(reason)
            }
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        return AutoCloseable {
            active = false
            context.unregisterReceiver(receiver)
        }
    }

    internal fun interruptionForEvent(action: String?, initialOrientation: Int, orientation: Int): PerformanceInterruption? =
        when (action) {
            Intent.ACTION_SCREEN_OFF -> PerformanceInterruption.SCREEN_NONINTERACTIVE
            Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED -> PerformanceInterruption.CHARGING_CHANGED
            PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> PerformanceInterruption.POWER_MODE_CHANGED
            Intent.ACTION_CONFIGURATION_CHANGED -> PerformanceInterruption.ORIENTATION_CHANGED.takeIf { orientation != initialOrientation }
            else -> null
        }
}
