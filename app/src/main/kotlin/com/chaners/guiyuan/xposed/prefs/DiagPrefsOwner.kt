package com.chaners.guiyuan.xposed.prefs

import android.content.SharedPreferences
import com.chaners.guiyuan.performance.OwnedActivityEvent
import com.chaners.guiyuan.settings.DIAG_LEVEL_KEY
import com.chaners.guiyuan.settings.DIAG_SNAPSHOT_REQUEST_KEY
import com.chaners.guiyuan.settings.DiagLevel
import com.chaners.guiyuan.settings.isDiagKey
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime
import com.chaners.guiyuan.xposed.PerformanceActivityCounters

internal object DiagPrefsOwner {
    private data class Binding(
        val prefs: SharedPreferences,
        val token: Any,
    )

    @Volatile private var binding: Binding? = null
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private val listenerRetirement = PrefListenerRetirement(
        OwnedActivityEvent.DIAG_LISTENER_REMOVED, OwnedActivityEvent.DIAG_LISTENER_REMOVE_FAILED,
    )

    val isBound: Boolean
        get() = binding != null

    internal data class BindResult(
        val detailed: Boolean,
    )

    @Synchronized
    @Suppress("TooGenericExceptionCaught")
    fun bind(
        prefs: SharedPreferences,
        forceDetailed: Boolean,
        onSnapshotRequested: (String) -> Unit = {},
        onChanged: (Boolean) -> Unit,
    ): BindResult {
        unbindLocked()

        val detailed =
            isDetailed(
                prefs = prefs,
                forceDetailed = forceDetailed,
            )
        val token = Any()
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
                if (!isCurrent(changed, token)) return@OnSharedPreferenceChangeListener
                when {
                    isDiagKey(key) -> {
                        val enabled = isDetailed(changed, forceDetailed)
                        if (isCurrent(changed, token)) onChanged(enabled)
                    }
                    key == DIAG_SNAPSHOT_REQUEST_KEY -> {
                        val request = changed.getString(DIAG_SNAPSHOT_REQUEST_KEY, null)
                        if (request != null && isCurrent(changed, token)) onSnapshotRequested(request)
                    }
                }
            }

        prefs.registerOnSharedPreferenceChangeListener(listener)
        PerformanceActivityCounters.ownedActivity(OwnedActivityEvent.DIAG_LISTENER_REGISTERED)
        binding = Binding(prefs, token)
        this.listener = listener

        var latest = detailed
        runCatching {
            onChanged(detailed)
            // A change before listener registration cannot produce a callback.
            latest = isDetailed(prefs, forceDetailed)
            if (latest != detailed) onChanged(latest)
        }.onFailure { error ->
            // An older callback must not retire a newer reentrant binding.
            if (binding?.token === token) {
                try {
                    unbindLocked()
                } catch (cleanup: Throwable) {
                    SysUiPresentationRuntime.throwIfFatal(cleanup)
                    if (cleanup !== error) error.addSuppressed(cleanup)
                }
            }
            throw error
        }

        return BindResult(
            detailed = latest,
        )
    }

    @Synchronized
    fun unbind() {
        unbindLocked()
    }

    private fun unbindLocked() {
        val old = binding
        val oldListener = listener
        binding = null
        listener = null
        // Retire the generation before entering the framework's listener monitor.
        listenerRetirement.unregister(old?.prefs, oldListener)
    }

    private fun isCurrent(
        prefs: SharedPreferences,
        token: Any,
    ): Boolean =
        binding?.let { it.prefs === prefs && it.token === token } ?: false

    private fun isDetailed(
        prefs: SharedPreferences,
        forceDetailed: Boolean,
    ): Boolean =
        forceDetailed ||
            prefs.getString(
                DIAG_LEVEL_KEY,
                DiagLevel.General.name,
            ) == DiagLevel.Detailed.name
}
