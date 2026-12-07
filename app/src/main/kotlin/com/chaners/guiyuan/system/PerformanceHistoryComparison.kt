package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.ActivitySummary

internal enum class ComparisonStatus {
    RECORDED_CONDITIONS_MATCH,
    INCOMPLETE,
    PROTOCOL_DIFFERS,
    DEVICE_UNVERIFIED,
    DEVICE_DIFFERS,
    CONFIG_UNVERIFIED,
    CONFIG_DIFFERS,
    ENVIRONMENT_UNVERIFIED,
    ENVIRONMENT_DIFFERS,
    WORKLOAD_UNVERIFIED,
}

internal enum class ComparisonMetric {
    CPU, MODEL_EVALUATIONS, MODEL_CHANGES, REDRAW_REQUESTS, COMPLETED_DRAWS, MODEL_MEAN_MS, DRAW_MEAN_MS,
}

internal data class ComparisonValue(
    val metric: ComparisonMetric,
    val earlier: Double?,
    val later: Double?,
    val relativeChangeEligible: Boolean = true,
) {
    fun relativeChange(): Double? {
        if (!relativeChangeEligible) return null
        val base = earlier ?: return null
        val value = later ?: return null
        if (base <= 0.0) return null
        return ((value / base - 1.0) * 100.0).takeIf(Double::isFinite)
    }
}

internal data class PerformanceHistoryComparison(
    val earlier: PerformanceResultSnapshot,
    val later: PerformanceResultSnapshot,
    val status: ComparisonStatus,
    val values: List<ComparisonValue>,
)

internal fun comparePerformanceHistory(
    earlier: PerformanceResultSnapshot,
    later: PerformanceResultSnapshot,
): PerformanceHistoryComparison {
    val before = earlier.state as? PerformanceState.Finished
    val after = later.state as? PerformanceState.Finished
    val status = comparisonStatus(earlier, later, before, after)
    val activityComparable = before?.let(::activityWindowsComparable) == true &&
        after?.let(::activityWindowsComparable) == true
    val cpuComparable = before?.scenario != PerformanceScenario.CONTROL_CENTER || activityComparable
    return PerformanceHistoryComparison(earlier, later, status, ComparisonMetric.entries.map { metric ->
        val coverage = before?.let { completeTimingCoverage(it, metric) } == true &&
            after?.let { completeTimingCoverage(it, metric) } == true
        ComparisonValue(
            metric, before?.let { comparisonMetric(it, metric) }, after?.let { comparisonMetric(it, metric) },
            relativeChangeEligible = status == ComparisonStatus.RECORDED_CONDITIONS_MATCH &&
                (if (metric == ComparisonMetric.CPU) cpuComparable else activityComparable && coverage),
        )
    })
}

private fun comparisonStatus(
    earlier: PerformanceResultSnapshot,
    later: PerformanceResultSnapshot,
    before: PerformanceState.Finished?,
    after: PerformanceState.Finished?,
): ComparisonStatus {
    if (before == null || after == null || !completeSeries(before) || !completeSeries(after)) return ComparisonStatus.INCOMPLETE
    val old = earlier.reportContext
    val new = later.reportContext
    if (before.plan.protocol == null || before.plan != after.plan ||
        old?.protocolVersion == null || old.protocolVersion != new?.protocolVersion
    ) return ComparisonStatus.PROTOCOL_DIFFERS
    if (before.scenario.exploratory || before.plan.requestsTrace) return ComparisonStatus.WORKLOAD_UNVERIFIED
    val oldDevice = deviceEvidence(old.device) ?: return ComparisonStatus.DEVICE_UNVERIFIED
    val newDevice = deviceEvidence(new.device) ?: return ComparisonStatus.DEVICE_UNVERIFIED
    if (oldDevice != newDevice) return ComparisonStatus.DEVICE_DIFFERS
    val oldConfig = old.appConfigFingerprint ?: return ComparisonStatus.CONFIG_UNVERIFIED
    val newConfig = new.appConfigFingerprint ?: return ComparisonStatus.CONFIG_UNVERIFIED
    if (oldConfig != newConfig) return ComparisonStatus.CONFIG_DIFFERS
    if ((before.rounds + after.rounds).any { it.endpointConditionsMatched == false || !it.observedEnvironmentChanges.isNullOrEmpty() }) {
        return ComparisonStatus.ENVIRONMENT_DIFFERS
    }
    val oldConditions = matchingEndpoints(before) ?: return ComparisonStatus.ENVIRONMENT_UNVERIFIED
    val newConditions = matchingEndpoints(after) ?: return ComparisonStatus.ENVIRONMENT_UNVERIFIED
    if (!oldConditions.matches(newConditions)) return ComparisonStatus.ENVIRONMENT_DIFFERS
    val environment = comparisonDisplayAndTemperature(before.rounds + after.rounds)
    if (environment != ComparisonStatus.RECORDED_CONDITIONS_MATCH) return environment
    if (!guidedReceiptsMatch(before) || !guidedReceiptsMatch(after)) return ComparisonStatus.WORKLOAD_UNVERIFIED
    return ComparisonStatus.RECORDED_CONDITIONS_MATCH
}

private fun deviceEvidence(device: RuntimeEnv?): List<String>? {
    if (device == null || device.sysUiVersionCode == null || device.sdk <= 0) return null
    return listOf(
        device.manufacturer, device.model, device.codename, device.androidVersion,
        device.sdk.toString(), device.osVersion, device.sysUiVersion, device.sysUiVersionCode.toString(),
    ).takeIf { fields -> fields.none { it.isBlank() || it == "—" || it.equals("unknown", ignoreCase = true) } }
}

private fun completeSeries(state: PerformanceState.Finished): Boolean =
    state.rounds.size == state.plan.mode.rounds && state.rounds.all { it.issue == null }

private fun matchingEndpoints(state: PerformanceState.Finished): PerformanceConditions? {
    val baseline = state.rounds.firstOrNull()?.before ?: return null
    return baseline.takeIf {
        state.rounds.all { round ->
            round.configMatched == true && round.before?.let(baseline::matches) == true &&
                round.after?.let(baseline::matches) == true
        }
    }
}

private const val COMPARISON_TEMPERATURE_SPAN_TENTHS = 20L

/** Conservative endpoint comparison, not proof of continuous temperature or refresh cadence. */
internal fun comparisonDisplayAndTemperature(rounds: List<PerformanceRound>): ComparisonStatus {
    val endpoints = rounds.flatMap { listOf(it.before, it.after) }
    val rates = endpoints.map { it?.displayModeRefreshMilliHz?.takeIf { rate -> rate > 0 } }
    val temperatures = endpoints.map { it?.temperatureTenths }
    val observedRates = rates.filterNotNull()
    val observedTemperatures = temperatures.filterNotNull()
    val temperatureSpan = if (observedTemperatures.isEmpty()) 0L else
        observedTemperatures.max().toLong() - observedTemperatures.min().toLong()
    if (observedRates.distinct().size > 1 || temperatureSpan > COMPARISON_TEMPERATURE_SPAN_TENTHS) {
        return ComparisonStatus.ENVIRONMENT_DIFFERS
    }
    if (rates.any { it == null } || temperatures.any { it == null }) return ComparisonStatus.ENVIRONMENT_UNVERIFIED
    return ComparisonStatus.RECORDED_CONDITIONS_MATCH
}

private fun guidedReceiptsMatch(state: PerformanceState.Finished): Boolean {
    if (state.scenario != PerformanceScenario.CONTROL_CENTER) return true
    val cycles = state.plan.protocol?.guidedCycles ?: return false
    return cycles > 0 && state.rounds.all {
        val summary = (it.activity as? ModuleActivityOutcome.Measured)?.value?.summary
        summary?.ccVisibility?.visibleHiddenPairs == cycles.toLong() &&
            summary?.ccExpansionEvidence?.fullRangeVisibleHiddenPairs == cycles.toLong()
    }
}

/** Require nominal overlap of at least 95% of each planned sample, not proof of workload identity. */
internal fun activityWindowsComparable(state: PerformanceState.Finished): Boolean {
    val plannedMs = (state.plan.protocol?.duration?.seconds ?: return false) * 1_000L
    val minimumMs = plannedMs - plannedMs / 20L
    return completeSeries(state) && state.rounds.all { round ->
        val cpu = (round.outcome as? CpuOutcome.Measured)?.value
        val activity = (round.activity as? ModuleActivityOutcome.Measured)?.value?.summary
        measuredWindowOverlap(cpu, activity)?.let { it >= minimumMs } == true
    }
}

private fun comparisonMetric(state: PerformanceState.Finished, metric: ComparisonMetric): Double? {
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
private fun completeTimingCoverage(state: PerformanceState.Finished, metric: ComparisonMetric): Boolean {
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
