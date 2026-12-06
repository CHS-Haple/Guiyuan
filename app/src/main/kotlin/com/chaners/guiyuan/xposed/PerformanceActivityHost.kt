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
    private var activeRequest: ActivityRequest? = null
    private var lastManualCreatedMs = 0L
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
        val previous = activeRequest
        if (request == previous) return
        if (request != null && previous != null && request.token == previous.token) {
            if (!PerformanceActivityCounters.advance(request, now)) return
            activeRequest = request
            handler.removeCallbacks(expiry)
            if (request.finishElapsedMs != null) finishCurrent()
            else scheduleExpiry(request, now)
            return
        }
        if (request?.manual == true &&
            (!request.initialManual || request.createdElapsedMs <= lastManualCreatedMs)) return
        discardCurrent()
        if (request == null) return

        if (request.manual) lastManualCreatedMs = request.createdElapsedMs
        activeRequest = request
        onComplete = completed
        PerformanceActivityCounters.begin(request, now, AndroidProbeClock)
        scheduleExpiry(request, now)
    }

    private fun scheduleExpiry(request: ActivityRequest, now: Long) {
        if (!handler.postDelayed(expiry, request.expiresElapsedMs - now)) discardCurrent()
    }

    private fun discardCurrent() {
        handler.removeCallbacks(expiry)
        activeRequest = null
        onComplete = null
        PerformanceActivityCounters.retire()
    }

    fun retire() {
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            handler.post { retire() }
            return
        }
        retired = true
        discardCurrent()
    }

    private fun finishCurrent() {
        val token = activeRequest?.token ?: return
        val callback = onComplete
        activeRequest = null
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
