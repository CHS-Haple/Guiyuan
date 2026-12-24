package com.chaners.guiyuan.xposed.prefs

import android.content.SharedPreferences
import com.chaners.guiyuan.performance.OwnedActivityEvent
import com.chaners.guiyuan.performance.PERFORMANCE_REQUEST_KEY
import com.chaners.guiyuan.settings.NativeFontAxis
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.isVisualPreferenceKey
import com.chaners.guiyuan.settings.readVisualCfg
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime
import com.chaners.guiyuan.xposed.PerformanceOwnedWorkCounters
import com.chaners.guiyuan.performance.OwnedWorkPath
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

internal object VisualPrefsOwner {
    private data class State(
        val source: SharedPreferences?,
        val token: Any?,
        val cfg: VisualCfg,
    )

    private val state = AtomicReference(State(null, null, VisualCfg()))
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private val listenerRetirement = PrefListenerRetirement(
        OwnedActivityEvent.VISUAL_LISTENER_REMOVED, OwnedActivityEvent.VISUAL_LISTENER_REMOVE_FAILED,
    )

    fun current(): VisualCfg = state.get().cfg

    @Synchronized
    @Suppress("TooGenericExceptionCaught")
    fun bind(
        source: SharedPreferences,
        onAxisRequest: () -> Unit = {},
        onPerformanceRequest: (String?) -> Unit = {},
        onChanged: (VisualCfg) -> Unit,
    ): VisualCfg {
        unbindLocked()

        val token = Any()
        val initial = resolve(source)
        val lastRequest = AtomicLong(0L)

        // A remote request may already exist before this SystemUI binding is installed.
        @Suppress("TooGenericExceptionCaught")
        fun deliverAxisRequest(request: Long) {
            if (request <= 0L || state.get().token !== token) return
            val previous = lastRequest.getAndSet(request)
            if (previous == request) return
            try {
                onAxisRequest()
            } catch (error: Throwable) {
                lastRequest.compareAndSet(request, previous)
                throw error
            }
        }

        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
                val axisRequest = key == NativeFontAxis.REQUEST_KEY
                val performanceRequest = key == PERFORMANCE_REQUEST_KEY
                val visualKey = !axisRequest && !performanceRequest && isVisualPreferenceKey(key)
                if (axisRequest || visualKey || performanceRequest) {
                    val before = state.get()
                    if (before.source === changed && before.token === token) {
                        if (axisRequest || key == null) {
                            deliverAxisRequest(changed.getLong(NativeFontAxis.REQUEST_KEY, 0L))
                        }
                        if (performanceRequest) {
                            onPerformanceRequest(changed.getString(PERFORMANCE_REQUEST_KEY, null))
                        }
                        if (visualKey) {
                            val next = resolve(changed)
                            var latest = state.get()
                            while (latest.source === changed && latest.token === token && latest.cfg != next) {
                                val pending = latest.copy(cfg = next)
                                if (state.compareAndSet(latest, pending)) {
                                    deliverCommittedChange(latest, pending, next, onChanged)
                                    break
                                }
                                latest = state.get()
                            }
                        }
                    }
                }
            }

        source.registerOnSharedPreferenceChangeListener(listener)
        PerformanceOwnedWorkCounters.ownedActivity(OwnedActivityEvent.VISUAL_LISTENER_REGISTERED)
        state.set(State(source, token, initial))
        this.listener = listener
        return try {
            onChanged(initial)
            deliverAxisRequest(source.getLong(NativeFontAxis.REQUEST_KEY, 0L))
            onPerformanceRequest(source.getString(PERFORMANCE_REQUEST_KEY, null))
            // Recheck writes that arrived before listener registration for native font axes.
            listener.onSharedPreferenceChanged(source, null)
            current()
        } catch (error: Throwable) {
            retireFailedBinding(token, error)
            throw error
        }
    }

    // A committed generation owns its callback failure until a newer generation wins.
    @Suppress("TooGenericExceptionCaught")
    private fun deliverCommittedChange(
        previous: State,
        pending: State,
        next: VisualCfg,
        onChanged: (VisualCfg) -> Unit,
    ) {
        try {
            onChanged(next)
        } catch (error: Throwable) {
            state.compareAndSet(pending, previous)
            throw error
        }
    }

    // Do not retire a new binding when its replaced generation fails late.
    @Suppress("TooGenericExceptionCaught")
    private fun retireFailedBinding(token: Any, error: Throwable) {
        if (state.get().token !== token) return
        try {
            unbindLocked()
        } catch (cleanup: Throwable) {
            SysUiPresentationRuntime.throwIfFatal(cleanup)
            if (cleanup !== error) error.addSuppressed(cleanup)
        } finally {
            val retired = state.get()
            if (retired.source == null && retired.token == null) {
                state.compareAndSet(retired, State(null, null, VisualCfg()))
            }
        }
    }

    @Synchronized
    fun unbind() {
        try {
            unbindLocked()
        } finally {
            val retired = state.get()
            if (retired.source == null && retired.token == null) {
                state.compareAndSet(retired, State(null, null, VisualCfg()))
            }
        }
    }

    private fun unbindLocked() {
        val old = state.getAndUpdate { it.copy(source = null, token = null) }
        val oldListener = listener
        listener = null
        // Retire the generation before entering the framework's listener monitor.
        listenerRetirement.unregister(old.source, oldListener)
    }

    private fun resolve(source: SharedPreferences): VisualCfg =
        PerformanceOwnedWorkCounters.measureOwnedWork(OwnedWorkPath.VISUAL_CONFIG) { source.readVisualCfg() }
}
