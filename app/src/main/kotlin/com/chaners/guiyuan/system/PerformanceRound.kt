package com.chaners.guiyuan.system

import kotlinx.serialization.Serializable

/** Endpoint observations, not proof of continuous physical display or thermal state. */
@Serializable
internal data class PerformanceConditions(
    val plugged: Int?,
    val temperatureTenths: Int?,
    val thermalStatus: Int?,
    val powerSave: Boolean?,
    val orientation: Int?,
    val brightness: Int?,
    val brightnessMode: Int?,
    val displayModeRefreshMilliHz: Int? = null,
) {
    val complete: Boolean get() =
        plugged != null && thermalStatus != null && powerSave != null &&
            orientation != null && brightness != null && brightnessMode != null

    fun changedFrom(other: PerformanceConditions): Boolean =
        differs(plugged, other.plugged) ||
            differs(thermalStatus, other.thermalStatus) ||
            differs(powerSave, other.powerSave) ||
            differs(orientation, other.orientation) ||
            differs(brightness, other.brightness) ||
            differs(brightnessMode, other.brightnessMode)

    /** Natural thermal, temperature, display and brightness fluctuations are descriptive. */
    fun controlledInputsChangedFrom(other: PerformanceConditions, recordPowerChanges: Boolean = false): Boolean =
        differs(orientation, other.orientation) || (!recordPowerChanges &&
            (differs(plugged, other.plugged) || differs(powerSave, other.powerSave)))

    fun matches(other: PerformanceConditions): Boolean =
        complete && other.complete && !changedFrom(other)

    private fun <T> differs(a: T?, b: T?): Boolean = a != null && b != null && a != b
}

@Serializable
internal data class PerformanceRound(
    val outcome: CpuOutcome,
    val activity: ModuleActivityOutcome = ModuleActivityOutcome.Unavailable(ModuleActivityFailure.SERVICE_UNAVAILABLE),
    val before: PerformanceConditions? = null,
    val after: PerformanceConditions? = null,
    val configMatched: Boolean? = null,
    val issue: PerformanceInterruption? = null,
    val trace: PerfettoTraceReceipt? = null,
    /** Null for older records; bounded distinct event types, not a complete event timeline. */
    val observedEnvironmentChanges: List<PerformanceInterruption>? = null,
) {
    val hasEnvironmentVariation: Boolean
        get() = configMatched == false || endpointConditionsMatched == false ||
            !observedEnvironmentChanges.isNullOrEmpty() ||
            (before?.temperatureTenths != null && after?.temperatureTenths != null && before.temperatureTenths != after.temperatureTenths) ||
            (before?.displayModeRefreshMilliHz != null && after?.displayModeRefreshMilliHz != null &&
                before.displayModeRefreshMilliHz != after.displayModeRefreshMilliHz)

    /** False means an observed difference, not missing endpoint evidence. */
    val endpointConditionsMatched: Boolean?
        get() {
            val start = before ?: return null
            val end = after ?: return null
            if (start.changedFrom(end)) return false
            return if (start.matches(end)) true else null
        }
}

internal data class PerformanceRepeatability(val median: Double, val min: Double, val max: Double)

internal fun cpuRepeatability(plan: PerformancePlan, rounds: List<PerformanceRound>): PerformanceRepeatability? {
    if (plan.mode.rounds != 3 || rounds.size != 3) return null
    // V8 records natural endpoint drift without aborting; do not aggregate unlike conditions.
    if (plan.protocol?.version == 8 && comparisonDisplayAndTemperature(rounds) != ComparisonStatus.RECORDED_CONDITIONS_MATCH) return null
    if (plan.requestsTrace && rounds.any { round ->
            round.trace?.let { receipt ->
                receipt.valid() && receipt.status == TraceCaptureStatus.SAVED &&
                    receipt.stopReason == TraceStopReason.SAMPLE_ENDED &&
                    receipt.inspection?.let {
                        it.scanComplete && !it.lossReported && it.allSourcesStarted && it.tracingDisabled &&
                            it.ftraceBundles > 0L && it.frameTimelinePackets > 0L &&
                            it.finalFlushFailed != true && (it.failedFlushes ?: 0L) == 0L
                    } == true
            } != true
        }) return null
    val baseline = rounds.first().before ?: return null
    val first = (rounds.first().outcome as? CpuOutcome.Measured)?.value ?: return null
    val observedGenerations = rounds.mapNotNull { (it.activity as? ModuleActivityOutcome.Measured)?.value?.runtimeSessionId }
    if (observedGenerations.distinct().size > 1) return null
    val values = rounds.map { round ->
        if (round.issue != null || !round.hasCompleteEndpointEvidence() || !round.observedEnvironmentChanges.isNullOrEmpty()) return null
        if (round.before?.let(baseline::matches) != true || round.after?.let(baseline::matches) != true) return null
        val sample = (round.outcome as? CpuOutcome.Measured)?.value ?: return null
        if (sample.pid != first.pid || sample.startTicks != first.startTicks) return null
        sample.coreEquivalentPercent?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
    }.sorted()
    return PerformanceRepeatability(values[1], values.first(), values.last())
}

/** Endpoint acceptance is distinct from independent scene verification. */
internal fun roundValidationIssue(
    mode: PerformanceMode,
    round: PerformanceRound,
    allowEnvironmentChanges: Boolean = false,
): PerformanceInterruption? {
    // Exploratory evidence is descriptive; a changed endpoint does not invalidate collection.
    if (mode == PerformanceMode.QUICK && allowEnvironmentChanges) return null
    if (round.configMatched == false) return PerformanceInterruption.ENVIRONMENT_CHANGED
    val before = round.before
    val after = round.after
    if (before != null && after != null && before.controlledInputsChangedFrom(after, recordPowerChanges = mode == PerformanceMode.QUICK)) {
        return PerformanceInterruption.ENVIRONMENT_CHANGED
    }
    // Missing or changed observational endpoints restrict comparison, not a completed capture.
    return null
}

private fun PerformanceRound.hasCompleteEndpointEvidence(): Boolean =
    configMatched == true && before?.complete == true && after?.complete == true

internal fun roundIdentityIssue(previous: PerformanceRound?, current: PerformanceRound): PerformanceInterruption? {
    val oldCpu = (previous?.outcome as? CpuOutcome.Measured)?.value
    val newCpu = (current.outcome as? CpuOutcome.Measured)?.value
    if (oldCpu != null && newCpu != null && (oldCpu.pid != newCpu.pid || oldCpu.startTicks != newCpu.startTicks)) {
        return PerformanceInterruption.PROCESS_CHANGED
    }
    val old = (previous?.activity as? ModuleActivityOutcome.Measured)?.value
    val new = (current.activity as? ModuleActivityOutcome.Measured)?.value
    return if (old != null && new != null && old.runtimeSessionId != new.runtimeSessionId) {
        PerformanceInterruption.RUNTIME_CHANGED
    } else null
}

/** Per-window descriptive rate, not evidence that operations were unnecessary. */
internal fun activityRate(count: Long, startElapsedMs: Long, endElapsedMs: Long): Double? {
    if (count < 0L || startElapsedMs < 0L || endElapsedMs <= startElapsedMs) return null
    return count.toDouble() * 1_000.0 / (endElapsedMs - startElapsedMs)
}
