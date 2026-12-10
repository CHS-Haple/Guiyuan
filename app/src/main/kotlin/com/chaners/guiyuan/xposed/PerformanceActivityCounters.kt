package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityMetric
import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.CcVisibilityEvidence
import com.chaners.guiyuan.performance.CcExpansionEvidence
import com.chaners.guiyuan.performance.RedrawOriginEvidence
import com.chaners.guiyuan.performance.SlowPath
import com.chaners.guiyuan.performance.SlowPathEvidence
import com.chaners.guiyuan.performance.OwnedWorkPath
import com.chaners.guiyuan.performance.OwnedWorkTiming
import com.chaners.guiyuan.performance.OwnedActivityEvent
import com.chaners.guiyuan.performance.OwnedActivityEvidence
import com.chaners.guiyuan.performance.DispatchPath
import com.chaners.guiyuan.performance.DispatchTimingEvidence
import com.chaners.guiyuan.performance.ModelSurface
import com.chaners.guiyuan.performance.ModelField
import com.chaners.guiyuan.performance.ModelLocationEvidence
import com.chaners.guiyuan.performance.ACTIVITY_FINISH_GRACE_MS
import java.util.concurrent.atomic.AtomicLongArray

/**
 * Data-only probe for existing Guiyuan model/render operations, never native hooks.
 * Hot-path disabled cost is one nullable volatile read and no allocation.
 */
internal enum class RedrawOrigin { MODEL, TINT, VISUAL, VIEWPORT, OTHER }

internal object PerformanceActivityCounters {
    internal class Active(request: ActivityRequest, val beganMs: Long, val clock: PerformanceProbeClock) {
        @Volatile
        var request = request
            private set

        fun advance(next: ActivityRequest, nowMs: Long): Boolean {
            if (!next.advances(request, nowMs)) return false
            request = next
            return true
        }
        val values = AtomicLongArray(ActivityMetric.entries.size)
        val redrawOrigins = AtomicLongArray(RedrawOrigin.entries.size + 3)
        val modelSurfaces = AtomicLongArray(ModelSurface.entries.size)
        val modelFields = AtomicLongArray(ModelSurface.entries.size * ModelField.entries.size)
        private val cc = CcVisibilityObservation()
        fun recordVisibility(visible: Boolean) = cc.record(visible)
        fun recordFraction(value: Float) = cc.recordFraction(value)
        fun finishVisibility() = cc.finish()
        fun finishExpansion() = cc.expansionEvidence()
        val modelTiming = PerformancePathTimingAccumulator()
        val drawTiming = PerformancePathTimingAccumulator()
        val stateReceipts = PerformanceStateReceiptObservation()
        val ownedWork = Array(OwnedWorkPath.entries.size) { PerformancePathTimingAccumulator() }
        val ownedActivity = AtomicLongArray(OwnedActivityEvent.entries.size)
        val dispatchTiming = Array(DispatchPath.entries.size * 2) { PerformancePathTimingAccumulator() }
        val slowPaths = PerformanceSlowPaths(clock)
        val beganNanos = slowPaths.anchorNs
    }

    @Volatile
    private var active: Active? = null

    internal inline fun <T> measureModel(surface: ModelSurface? = null, block: () -> T): T =
        measurePath(ActivityMetric.MODEL_EVALUATIONS, surface, block)

    fun modelChanged(surface: ModelSurface, before: RenderModel?, after: RenderModel?, preview: Boolean) {
        val session = active ?: return
        if (!session.receiptAllowed()) return
        session.values.incrementAndGet(ActivityMetric.MODEL_CHANGED.ordinal)
        session.modelSurfaces.incrementAndGet(surface.ordinal)
        val flags = changedModelFields(before, after, preview)
        for (field in ModelField.entries) {
            if ((flags and (1 shl field.ordinal)) != 0) {
                session.modelFields.incrementAndGet(surface.ordinal * ModelField.entries.size + field.ordinal)
            }
        }
    }

    fun redrawRequested(origin: RedrawOrigin = RedrawOrigin.OTHER) {
        val session = active ?: return
        if (!session.receiptAllowed()) return
        session.values.incrementAndGet(ActivityMetric.REDRAW_REQUESTS.ordinal)
        session.redrawOrigins.incrementAndGet(origin.ordinal)
    }

    fun directTransitionInvalidation() {
        active?.takeIf { it.receiptAllowed() }?.redrawOrigins?.incrementAndGet(RedrawOrigin.entries.size)
    }

    fun visibilityRedraw(revealed: Boolean) {
        active?.takeIf { it.receiptAllowed() }?.redrawOrigins?.incrementAndGet(RedrawOrigin.entries.size + if (revealed) 1 else 2)
    }

    internal inline fun <T> measureDraw(surface: ModelSurface? = null, block: () -> T): T =
        measurePath(ActivityMetric.COMPLETED_DRAWS, surface, block)

    private val modelSlowPaths = arrayOf(SlowPath.MODEL_HOME, SlowPath.MODEL_CONTROL_CENTER,
        SlowPath.MODEL_KEYGUARD, SlowPath.MODEL_AOD)
    private val drawSlowPaths = arrayOf(SlowPath.DRAW_HOME, SlowPath.DRAW_CONTROL_CENTER,
        SlowPath.DRAW_KEYGUARD, SlowPath.DRAW_AOD)

    // The disabled path never reads the clock or allocates a lambda.
    private inline fun <T> measurePath(metric: ActivityMetric, surface: ModelSurface?, block: () -> T): T {
        val session = active ?: return block()
        val started = session.clock.nowNs()
        if (!session.withinLease(started)) return block()
        val model = metric == ActivityMetric.MODEL_EVALUATIONS
        if (model) session.values.incrementAndGet(metric.ordinal)
        val result = block()
        val ended = session.clock.nowNs()
        val elapsed = ended - started
        if (active === session && session.withinLease(ended)) {
            if (!model) session.values.incrementAndGet(metric.ordinal)
            (if (model) session.modelTiming else session.drawTiming).record(elapsed)
            if (elapsed >= SlowPathEvidence.THRESHOLD_NS) {
                val paths = if (model) modelSlowPaths else drawSlowPaths
                val path = surface?.let { paths[it.ordinal] } ?: if (model) SlowPath.MODEL else SlowPath.DRAW
                session.slowPaths.record(path, started, elapsed)
            }
        }
        return result
    }

    /** Observe the existing call result without changing native/collector behavior. */
    internal inline fun <T : Any> observeStateReceipt(source: StateReceiptSource, block: () -> T?): T? {
        val session = active ?: return block()
        val started = session.clock.nowNs()
        if (!session.withinLease(started)) return block()
        val result = block()
        val ended = session.clock.nowNs()
        val elapsed = ended - started
        if (active === session && session.withinLease(ended)) {
            session.stateReceipts.record(source, result != null, elapsed, started - session.beganNanos)
            if (elapsed >= SlowPathEvidence.THRESHOLD_NS) {
                val path = SlowPath.entries[2 + source.ordinal * 2 + if (result != null) 0 else 1]
                session.slowPaths.record(path, started, elapsed)
            }
        }
        return result
    }

    /** Existing owned work only; no new callback, task or listener. */
    internal inline fun <T> measureOwnedWork(path: OwnedWorkPath, block: () -> T): T {
        val session = active ?: return block()
        val started = session.clock.nowNs()
        if (!session.withinLease(started)) return block()
        val result = block()
        val ended = session.clock.nowNs()
        val elapsed = ended - started
        if (active === session && session.withinLease(ended)) {
            session.ownedWork[path.ordinal].record(elapsed)
            if (elapsed >= SlowPathEvidence.THRESHOLD_NS) {
                session.slowPaths.record(path.slowPath, started, elapsed)
            }
        }
        return result
    }

    /**
     * The disabled path returns the original Runnable. A queued wrapper retains
     * only its token and enqueue time, never the observation's storage or clock.
     */
    fun wrapDispatch(path: DispatchPath, task: Runnable): Runnable {
        val session = active ?: return task
        val queued = session.clock.nowNs()
        if (!session.withinLease(queued)) return task
        val token = session.request.token
        return Runnable { runDispatched(path, token, queued, task) }
    }

    private fun runDispatched(path: DispatchPath, token: String, queued: Long, task: Runnable) {
        val session = active
        if (session == null || session.request.token != token) {
            task.run()
            return
        }
        val started = session.clock.nowNs()
        if (!session.withinLease(started)) {
            task.run()
            return
        }
        val index = path.ordinal * 2
        session.dispatchTiming[index].record(started - queued)
        task.run()
        val ended = session.clock.nowNs()
        if (active === session && session.withinLease(ended)) {
            session.dispatchTiming[index + 1].record(ended - started)
        }
    }

    // BOOTTIME is only available in production; relative host clocks are not
    // interpreted as absolute elapsedRealtime. Grace bounds late main expiry.
    private fun Active.withinLease(nowNs: Long): Boolean =
        !clock.bootTime || (nowNs >= beganNanos &&
            nowNs / 1_000_000L - request.expiresElapsedMs <= ACTIVITY_FINISH_GRACE_MS)

    private fun Active.receiptAllowed(): Boolean = !clock.bootTime || withinLease(clock.nowNs())

    fun ownedActivity(event: OwnedActivityEvent) {
        active?.takeIf { it.receiptAllowed() }?.ownedActivity?.incrementAndGet(event.ordinal)
    }

    fun ccVisibilityReceived(visible: Boolean) {
        active?.takeIf { it.receiptAllowed() }?.recordVisibility(visible)
    }

    fun ccFractionReceived(fraction: Float?) {
        if (fraction != null) active?.takeIf { it.receiptAllowed() }?.recordFraction(fraction)
    }

    /** Called only by the host's main-thread, single-writer session owner. */
    fun begin(request: ActivityRequest, nowMs: Long, clock: PerformanceProbeClock = PerformanceProbeClock.relative) {
        active = Active(request, nowMs, clock)
    }

    /** Preserve the same counters across continuous renewals and explicit completion. */
    fun advance(next: ActivityRequest, nowMs: Long): Boolean = active?.advance(next, nowMs) == true

    /** Retires the active observation before assembling and validating its evidence. */
    fun finish(token: String, nowMs: Long): ActivitySummary? {
        val previous = active ?: return null
        if (previous.request.token != token) return null
        active = null
        if (!previous.request.acceptsObservation(previous.beganMs, nowMs)) return null
        val modelTiming = previous.modelTiming.finish()
        val drawTiming = previous.drawTiming.finish()
        val values = previous.values
        val receipts = previous.stateReceipts.finish()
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
            modelLocations = ModelLocationEvidence(
                List(ModelSurface.entries.size) { previous.modelSurfaces.get(it) },
                List(ModelSurface.entries.size * ModelField.entries.size) { previous.modelFields.get(it) },
            ).takeIf { it.valid(values.get(ActivityMetric.MODEL_CHANGED.ordinal)) },
            redrawEvidence = RedrawOriginEvidence(
                model = previous.redrawOrigins.get(RedrawOrigin.MODEL.ordinal),
                tint = previous.redrawOrigins.get(RedrawOrigin.TINT.ordinal),
                visual = previous.redrawOrigins.get(RedrawOrigin.VISUAL.ordinal),
                viewport = previous.redrawOrigins.get(RedrawOrigin.VIEWPORT.ordinal),
                other = previous.redrawOrigins.get(RedrawOrigin.OTHER.ordinal),
                nativeTransition = previous.redrawOrigins.get(RedrawOrigin.entries.size),
                visibilityRevealed = previous.redrawOrigins.get(RedrawOrigin.entries.size + 1),
                redundantVisible = previous.redrawOrigins.get(RedrawOrigin.entries.size + 2),
            ),
            ccExpansionEvidence = previous.finishExpansion(),
            stateReceipts = receipts,
            statePathTiming = previous.stateReceipts.timingSnapshot(receipts, nowMs - previous.beganMs),
            slowPaths = previous.slowPaths.finish(nowMs - previous.beganMs),
            ownedWorkTiming = finishOwnedWork(previous),
            ownedActivity = OwnedActivityEvidence(List(OwnedActivityEvent.entries.size) { previous.ownedActivity.get(it) }).takeIf { it.valid() },
            dispatchTiming = finishDispatchTiming(previous),
        )
    }

    private fun finishOwnedWork(previous: Active): OwnedWorkTiming? {
        val paths = previous.ownedWork.map { it.finish() ?: return null }
        return OwnedWorkTiming(paths).takeIf { it.valid() }
    }

    private fun finishDispatchTiming(previous: Active): DispatchTimingEvidence? {
        val paths = previous.dispatchTiming.map { it.finish() ?: return null }
        return DispatchTimingEvidence(paths).takeIf { it.valid() }
    }

    fun retire() {
        active = null
    }
}

/** Active only under an explicit request; one short lock protects native event ordering. */
private class CcVisibilityObservation {
    private var receipts = 0L
    private var pairs = 0L
    private var fractionReceipts = 0L
    private var fullRangePairs = 0L
    private var sawVisible = false
    private var sawNearlyFull = false
    private var returnedNearZero = false
    private var closed = false

    @Synchronized
    fun record(visible: Boolean) {
        if (closed) return
        receipts++
        if (visible) recordVisible() else recordHidden()
    }

    /** Only the outer synchronized record() entry point calls these helpers. */
    private fun recordVisible() {
        if (sawVisible) return
        sawVisible = true
        sawNearlyFull = false
        returnedNearZero = false
    }

    private fun recordHidden() {
        if (!sawVisible) return
        pairs++
        if (sawNearlyFull && returnedNearZero) fullRangePairs++
        sawVisible = false
        sawNearlyFull = false
        returnedNearZero = false
    }

    @Synchronized
    fun recordFraction(value: Float) {
        if (closed || !validNativeFraction(value)) return
        fractionReceipts++
        if (!sawVisible) return
        if (value >= 0.98f) sawNearlyFull = true
        if (sawNearlyFull && value <= 0.02f) returnedNearZero = true
    }

    private fun validNativeFraction(value: Float): Boolean =
        value.isFinite() && value >= 0f && value <= 1f

    @Synchronized
    fun finish(): CcVisibilityEvidence? {
        closed = true
        return if (receipts == 0L) null else CcVisibilityEvidence(receipts, pairs)
    }

    @Synchronized
    fun expansionEvidence(): CcExpansionEvidence? =
        if (fractionReceipts == 0L) null else
            CcExpansionEvidence(fractionReceipts, fullRangePairs)
}
