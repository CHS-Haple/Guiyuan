package com.chaners.guiyuan.xposed.prefs

import android.content.SharedPreferences
import com.chaners.guiyuan.xposed.RetirementGate
import com.chaners.guiyuan.xposed.PerformanceOwnedWorkCounters
import com.chaners.guiyuan.performance.OwnedActivityEvent

// Keep the registered listener reachable until framework removal succeeds.
internal class PrefListenerRetirement(
    private val removed: OwnedActivityEvent,
    private val failed: OwnedActivityEvent,
) {
    private data class Registration(
        val prefs: SharedPreferences,
        val listener: SharedPreferences.OnSharedPreferenceChangeListener,
    )

    private val retirement = RetirementGate<Registration>()

    fun unregister(
        prefs: SharedPreferences?,
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) {
        val registration =
            retirement.pending ?: if (prefs != null && listener != null) {
                Registration(prefs, listener)
            } else {
                null
            }
        registration?.let { old ->
            retirement.release(old) {
                var succeeded = false
                try {
                    old.prefs.unregisterOnSharedPreferenceChangeListener(old.listener)
                    succeeded = true
                    0
                } finally {
                    PerformanceOwnedWorkCounters.ownedActivity(if (succeeded) removed else failed)
                }
            }
        }
    }
}
