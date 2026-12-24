package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.ActivitySummary

internal fun comparisonMetric(state: PerformanceState.Finished, metric: ComparisonMetric): Double? {
    if (!completeSeries(state)) return null
    if (metric == ComparisonMetric.CPU) {
        if (state.plan.mode == PerformanceMode.STANDARD) return cpuRepeatability(state.plan, state.rounds)?.median
        val sample = state.rounds.singleOrNull()?.outcome as? CpuOutcome.Measured
        return sample?.value?.coreEquivalentPercent?.takeIf { it.isFinite() && it >= 0.0 }
    }
    val activity = state.rounds.map { (it.activity as? ModuleActivityOutcome.Measured)?.value ?: return null }
    if (activity.map { it.runtimeSessionId }.distinct().size != 1) return null
    val values = activity.map { moduleMetric(it.summary, metric) ?: return null }.sorted()
    return values[values.size / 2]
}

/** A partial mean is descriptive; a relative mean requires every counted call to be timed. */
internal fun completeTimingCoverage(state: PerformanceState.Finished, metric: ComparisonMetric): Boolean {
    if (metric != ComparisonMetric.MODEL_MEAN_MS && metric != ComparisonMetric.DRAW_MEAN_MS) return true
    return state.rounds.all { round ->
        val summary = (round.activity as? ModuleActivityOutcome.Measured)?.value?.summary
        summary != null && comparisonTiming(summary, metric, complete = true) != null
    }
}

private fun comparisonTiming(summary: ActivitySummary, metric: ComparisonMetric, complete: Boolean = false): ActivityPathTiming? {
    val (timing, operations) = when (metric) {
        ComparisonMetric.MODEL_MEAN_MS -> summary.modelTiming to summary.modelEvaluations
        ComparisonMetric.DRAW_MEAN_MS -> summary.drawTiming to summary.completedDraws
        else -> return null
    }
    return timing?.takeIf { it.valid() && it.samples <= operations && (!complete || it.samples == operations) }
}

private fun moduleMetric(summary: ActivitySummary, metric: ComparisonMetric): Double? {
    val count = when (metric) {
        ComparisonMetric.MODEL_EVALUATIONS -> summary.modelEvaluations
        ComparisonMetric.MODEL_CHANGES -> summary.modelChanges
        ComparisonMetric.REDRAW_REQUESTS -> summary.redrawRequests
        ComparisonMetric.COMPLETED_DRAWS -> summary.completedDraws
        ComparisonMetric.MODEL_MEAN_MS, ComparisonMetric.DRAW_MEAN_MS ->
            return comparisonTiming(summary, metric)?.meanNs?.div(1_000_000.0)
        ComparisonMetric.CPU -> return null
    }
    return activityRate(count, summary.observedFromElapsedMs, summary.observedUntilElapsedMs)
}
