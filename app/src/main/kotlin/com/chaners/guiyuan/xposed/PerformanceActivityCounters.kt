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
    internal class Active(val request: ActivityRequest, val beganMs: Long) {
        val values = AtomicLongArray(ActivityMetric.entries.size)
        private val cc = CcVisibilityObservation()
        fun recordVisibility(visible: Boolean) = cc.record(visible)
        fun finishVisibility() = cc.finish()
        val modelTiming = PerformancePathTimingAccumulator()
        val drawTiming = PerformancePathTimingAccumulator()
        val stateReceipts = PerformanceStateReceiptObservation()
    }

    @Volatile
    private var active: Active? = null

    internal inline fun <T> measureModel(block: () -> T): T = measurePath(ActivityMetric.MODEL_EVALUATIONS, block)

    fun modelChanged() {
        active?.values?.incrementAndGet(ActivityMetric.MODEL_CHANGED.ordinal)
    }

    fun redrawRequested() {
        active?.values?.incrementAndGet(ActivityMetric.REDRAW_REQUESTS.ordinal)
    }

    internal inline fun <T> measureDraw(block: () -> T): T = measurePath(ActivityMetric.COMPLETED_DRAWS, block)

    // The disabled path never reads the clock or allocates a lambda.
    private inline fun <T> measurePath(metric: ActivityMetric, block: () -> T): T {
        val session = active ?: return block()
        val model = metric == ActivityMetric.MODEL_EVALUATIONS
        if (model) session.values.incrementAndGet(metric.ordinal)
        val started = System.nanoTime()
        val result = block()
        val elapsed = System.nanoTime() - started
        if (active === session) {
            if (!model) session.values.incrementAndGet(metric.ordinal)
            (if (model) session.modelTiming else session.drawTiming).record(elapsed)
        }
        return result
    }

    /** Observe the existing call result without changing native/collector behavior. */
    internal inline fun <T : Any> observeStateReceipt(source: StateReceiptSource, block: () -> T?): T? {
        val session = active ?: return block()
        val result = block()
        if (active === session) session.stateReceipts.record(source, result != null)
        return result
    }

    fun ccVisibilityReceived(visible: Boolean) {
        active?.recordVisibility(visible)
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
        val modelTiming = previous.modelTiming.finish()
        val drawTiming = previous.drawTiming.finish()
        val values = previous.values
        return ActivitySummary(
            token = token,
            observedFromElapsedMs = previous.beganMs,
            observedUntilElapsedMs = nowMs,
            modelEvaluations = values.get(ActivityMetric.MODEL_EVALUATIONS.ordinal),
            modelChanges = values.get(ActivityMetric.MODEL_CHANGED.ordinal),
            redrawRequests = values.get(ActivityMetric.REDRAW_REQUESTS.ordinal),
            completedDraws = values.get(ActivityMetric.COMPLETED_DRAWS.ordinal),
            ccVisibility = previous.finishVisibility(),
            modelTiming = modelTiming,
            drawTiming = drawTiming,
            stateReceipts = previous.stateReceipts.finish(),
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
