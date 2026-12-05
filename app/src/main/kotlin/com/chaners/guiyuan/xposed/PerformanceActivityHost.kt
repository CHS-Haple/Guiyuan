package com.chaners.guiyuan.xposed

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.ActivitySummary

/**
 * One expiry callback per active test. The runtime preferences observer already
 * exists in VisualPrefsOwner, so this owner registers no additional listener.
 */
internal object PerformanceActivityHost {
    private val handler = Handler(Looper.getMainLooper())
    private var activeToken: String? = null
    private var onComplete: ((ActivitySummary) -> Unit)? = null
    private var retired = false
    private val expiry = Runnable { finishCurrent() }

    fun onRequest(
        raw: String?,
        generationBeganElapsedMs: Long,
        completed: (ActivitySummary) -> Unit,
    ) {
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            handler.post { onRequest(raw, generationBeganElapsedMs, completed) }
            return
        }
        if (retired) return
        val now = SystemClock.elapsedRealtime()
        val request = ActivityRequest.decode(raw, now)
            ?.takeIf { it.belongsToGeneration(generationBeganElapsedMs) }
        if (request?.token == activeToken) return

        handler.removeCallbacks(expiry)
        PerformanceActivityCounters.retire()
        activeToken = null
        onComplete = null
        if (request == null) return

        activeToken = request.token
        onComplete = completed
        PerformanceActivityCounters.begin(request, now, AndroidProbeClock)
        if (!handler.postDelayed(expiry, request.expiresElapsedMs - now)) {
            activeToken = null
            onComplete = null
            PerformanceActivityCounters.retire()
        }
    }

    fun retire() {
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            handler.post { retire() }
            return
        }
        retired = true
        handler.removeCallbacks(expiry)
        activeToken = null
        onComplete = null
        PerformanceActivityCounters.retire()
    }

    private fun finishCurrent() {
        val token = activeToken ?: return
        val callback = onComplete
        activeToken = null
        onComplete = null
        PerformanceActivityCounters.finish(token, SystemClock.elapsedRealtime())?.let { result ->
            runCatching { callback?.invoke(result) }.onFailure { error ->
                SysUiFatal.rethrow(error)
                Log.w("CombinedStatus", "Unable to publish optional performance summary", error)
            }
        }
    }
}

/** Primitive return values avoid boxing every timestamp on the active path. */
private object AndroidProbeClock : PerformanceProbeClock {
    override val bootTime = true
    override fun nowNs() = SystemClock.elapsedRealtimeNanos()
    override fun linuxTid() = android.os.Process.myTid()
}
