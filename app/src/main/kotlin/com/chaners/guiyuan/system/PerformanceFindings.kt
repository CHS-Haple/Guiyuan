package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.ActivitySummary

/** Descriptive evidence from complete, same-generation module observations. */
internal data class ModulePathFinding(val samples: Long, val totalNs: Long, val longestNs: Long)

internal data class PerformanceFindings(
    val observedRounds: Int,
    val model: ModulePathFinding?,
    val draw: ModulePathFinding?,
    val avoidedVisibilityInvalidations: Long?,
)

internal fun performanceFindings(state: PerformanceState): PerformanceFindings? {
    val finished = state as? PerformanceState.Finished ?: return null
    val rounds = finished.rounds
    if (rounds.size != state.plan.mode.rounds || rounds.any { it.issue != null }) return null
    val observations = rounds.map { (it.activity as? ModuleActivityOutcome.Measured)?.value ?: return null }
    if (observations.map { it.runtimeSessionId }.distinct().size != 1) return null
    val summaries = observations.map { it.summary }
    val admitted = if (state.scenario.exploratory) {
        exploratoryWindowsComplete(finished.plan, summaries)
    } else activityWindowsComparable(finished)
    if (!admitted) return null
    return summarizeModuleObservations(summaries)
}

/** One valid returned observation remains descriptive even if the series cannot be combined. */
internal fun singleRoundFindings(round: PerformanceRound): PerformanceFindings? {
    val summary = (round.activity as? ModuleActivityOutcome.Measured)?.value?.summary ?: return null
    if (summary.observedFromElapsedMs < 0L || summary.observedUntilElapsedMs <= summary.observedFromElapsedMs) return null
    return summarizeModuleObservations(listOf(summary))
}

private fun summarizeModuleObservations(summaries: List<ActivitySummary>): PerformanceFindings =
    PerformanceFindings(
        observedRounds = summaries.size,
        model = pathFinding(summaries, ActivitySummary::modelTiming, ActivitySummary::modelEvaluations),
        draw = pathFinding(summaries, ActivitySummary::drawTiming, ActivitySummary::completedDraws),
        avoidedVisibilityInvalidations = sumNonnegative(summaries.map { it.redrawEvidence?.redundantVisible }),
    )

private fun pathFinding(
    summaries: List<ActivitySummary>,
    timing: (ActivitySummary) -> ActivityPathTiming?,
    operations: (ActivitySummary) -> Long,
): ModulePathFinding? {
    val paths = summaries.map { summary ->
        timing(summary)?.takeIf { it.valid() && it.samples <= operations(summary) } ?: return null
    }
    val count = sumNonnegative(paths.map { it.samples }) ?: return null
    val total = sumNonnegative(paths.map { it.totalNs }) ?: return null
    return ModulePathFinding(count, total, paths.maxOf { it.maxNs })
}

private fun sumNonnegative(values: List<Long?>): Long? {
    var total = 0L
    for (value in values) {
        if (value == null || value < 0L || value > Long.MAX_VALUE - total) return null
        total += value
    }
    return total
}

private fun exploratoryWindowsComplete(plan: PerformancePlan, summaries: List<ActivitySummary>): Boolean {
    val protocol = plan.protocol ?: return false
    val minimum = protocol.duration?.seconds?.times(1_000L)?.let { it - it / 20L } ?: 1L
    return summaries.all {
        it.observedFromElapsedMs >= 0L &&
            it.observedUntilElapsedMs > it.observedFromElapsedMs &&
            it.observedUntilElapsedMs - it.observedFromElapsedMs >= minimum
    }
}
