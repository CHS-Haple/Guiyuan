package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityMetric
import com.chaners.guiyuan.performance.ModelSurface
import com.chaners.guiyuan.performance.ModelField
import com.chaners.guiyuan.performance.SlowPath
import com.chaners.guiyuan.performance.SlowPathEvidence

/** Existing model and render receipt paths; observation ownership stays with PerformanceActivityCounters. */
internal object PerformanceRenderCounters {
    internal inline fun <T> measureModel(surface: ModelSurface? = null, block: () -> T): T =
        measurePath(ActivityMetric.MODEL_EVALUATIONS, surface, block)

    fun modelChanged(surface: ModelSurface, before: RenderModel?, after: RenderModel?, preview: Boolean) {
        val session = PerformanceActivityCounters.currentObservation ?: return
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
        val session = PerformanceActivityCounters.currentObservation ?: return
        if (!session.receiptAllowed()) return
        session.values.incrementAndGet(ActivityMetric.REDRAW_REQUESTS.ordinal)
        session.redrawOrigins.incrementAndGet(origin.ordinal)
    }

    fun directTransitionInvalidation() {
        PerformanceActivityCounters.currentObservation?.takeIf { it.receiptAllowed() }?.redrawOrigins?.incrementAndGet(RedrawOrigin.entries.size)
    }

    fun visibilityRedraw(revealed: Boolean) {
        PerformanceActivityCounters.currentObservation?.takeIf { it.receiptAllowed() }?.redrawOrigins?.incrementAndGet(RedrawOrigin.entries.size + if (revealed) 1 else 2)
    }

    internal inline fun <T> measureDraw(surface: ModelSurface? = null, block: () -> T): T =
        measurePath(ActivityMetric.COMPLETED_DRAWS, surface, block)

    private val modelSlowPaths = arrayOf(SlowPath.MODEL_HOME, SlowPath.MODEL_CONTROL_CENTER,
        SlowPath.MODEL_KEYGUARD, SlowPath.MODEL_AOD)
    private val drawSlowPaths = arrayOf(SlowPath.DRAW_HOME, SlowPath.DRAW_CONTROL_CENTER,
        SlowPath.DRAW_KEYGUARD, SlowPath.DRAW_AOD)

    // The disabled path never reads the clock or allocates a lambda.
    private inline fun <T> measurePath(metric: ActivityMetric, surface: ModelSurface?, block: () -> T): T {
        val session = PerformanceActivityCounters.currentObservation ?: return block()
        val started = session.clock.nowNs()
        if (!session.withinLease(started)) return block()
        val model = metric == ActivityMetric.MODEL_EVALUATIONS
        if (model) session.values.incrementAndGet(metric.ordinal)
        val result = block()
        val ended = session.clock.nowNs()
        val elapsed = ended - started
        if (PerformanceActivityCounters.currentObservation === session && session.withinLease(ended)) {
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
}
