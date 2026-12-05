package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityMetric
import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.CcVisibilityEvidence
import java.util.concurrent.atomic.AtomicLongArray

/**
 * Data-only probe for existing Guiyuan model/render operations, never native hooks.
 * Hot-path disabled cost is one nullable volatile read and no allocation.
 */
internal object PerformanceActivityCounters {
    private class Active(val request: ActivityRequest, val beganMs: Long) {
        val values = AtomicLongArray(ActivityMetric.entries.size)
        val cc = CcVisibilityObservation()
    }

    @Volatile
    private var active: Active? = null

    fun modelEvaluated() {
        active?.values?.incrementAndGet(ActivityMetric.MODEL_EVALUATIONS.ordinal)
    }

    fun modelChanged() {
        active?.values?.incrementAndGet(ActivityMetric.MODEL_CHANGED.ordinal)
    }

    fun redrawRequested() {
        active?.values?.incrementAndGet(ActivityMetric.REDRAW_REQUESTS.ordinal)
    }

    fun completedDraw() {
        active?.values?.incrementAndGet(ActivityMetric.COMPLETED_DRAWS.ordinal)
    }

    fun ccVisibilityReceived(visible: Boolean) {
        active?.cc?.record(visible)
    }

    /** Called only by the host's main-thread, single-writer session owner. */
    fun begin(request: ActivityRequest, nowMs: Long) {
        active = Active(request, nowMs)
    }

    /** Ends exposure before reading the four monotonic counters. */
    fun finish(token: String, nowMs: Long): ActivitySummary? {
        val previous = active ?: return null
        if (previous.request.token != token) return null
        active = null
        if (!previous.request.acceptsObservation(previous.beganMs, nowMs)) return null
        val values = previous.values
        return ActivitySummary(
            token = token,
            observedFromElapsedMs = previous.beganMs,
            observedUntilElapsedMs = nowMs,
            modelEvaluations = values.get(ActivityMetric.MODEL_EVALUATIONS.ordinal),
            modelChanges = values.get(ActivityMetric.MODEL_CHANGED.ordinal),
            redrawRequests = values.get(ActivityMetric.REDRAW_REQUESTS.ordinal),
            completedDraws = values.get(ActivityMetric.COMPLETED_DRAWS.ordinal),
            ccVisibility = previous.cc.finish(),
        )
    }

    fun retire() {
        active = null
    }
}

/** Only active tests observe existing callbacks. Duplicates and unmatched edges cannot add pairs. */
private class CcVisibilityObservation {
    private var receipts = 0L
    private var pairs = 0L
    private var sawVisible = false
    private var closed = false

    @Synchronized
    fun record(visible: Boolean) {
        if (closed) return
        receipts++
        if (visible) {
            sawVisible = true
        } else if (sawVisible) {
            pairs++
            sawVisible = false
        }
    }

    @Synchronized
    fun finish(): CcVisibilityEvidence? {
        closed = true
        return if (receipts == 0L) null else CcVisibilityEvidence(receipts, pairs)
    }
}
