package com.chaners.guiyuan.system

internal enum class PerformanceTimedPhase { PREPARATION, SAMPLING }

/** Monotonic planned-window timing, never used as measurement evidence. */
internal data class PerformancePhaseTiming(
    val round: Int,
    val phase: PerformanceTimedPhase,
    val startedMs: Long,
    val durationSeconds: Int?,
    val endedMs: Long? = null,
) {
    val deadlineMs: Long? get() = durationSeconds?.let { startedMs + it * 1_000L }
    fun elapsedMs(nowMs: Long): Long {
        val elapsed = ((endedMs ?: nowMs) - startedMs).coerceAtLeast(0L)
        return durationSeconds?.let { minOf(elapsed, it * 1_000L) } ?: elapsed
    }
}

internal fun performanceMonotonicMs(): Long = System.nanoTime() / 1_000_000L

internal data class PerformanceProgress(
    val fraction: Float,
    val remainingSeconds: Int,
    val awaitingBoundary: Boolean,
    val phaseRemainingSeconds: Int? = null,
)

/** Preparation and sampling contribute their actual planned durations; untimed IO is excluded. */
internal fun performanceProgress(
    state: PerformanceState,
    round: Int,
    timing: PerformancePhaseTiming?,
    nowMs: Long,
): PerformanceProgress {
    val protocol = state.plan.protocol ?: return PerformanceProgress(0f, 0, false)
    val prepareMs = protocol.preparationSeconds * 1_000L
    val sampleMs = (protocol.duration ?: return PerformanceProgress(0f, 0, false)).seconds * 1_000L
    val perRound = prepareMs + sampleMs
    val total = perRound * state.plan.mode.rounds
    val phase = when (state) {
        is PerformanceState.Preparing -> PerformanceTimedPhase.PREPARATION
        is PerformanceState.Running -> PerformanceTimedPhase.SAMPLING
        else -> null
    }
    val current = timing?.takeIf { it.round == round && it.phase == phase }
    val elapsed = current?.elapsedMs(nowMs) ?: 0L
    val completed = when (state) {
        is PerformanceState.Preparing -> elapsed
        is PerformanceState.Running -> prepareMs + elapsed
        is PerformanceState.Collecting -> perRound
        else -> 0L
    }
    val done = ((round - 1) * perRound + completed).coerceIn(0L, total)
    return PerformanceProgress(
        fraction = (done.toDouble() / total).toFloat(),
        remainingSeconds = ((total - done + 999L) / 1_000L).toInt(),
        awaitingBoundary = current?.deadlineMs?.let { nowMs >= it } == true,
        phaseRemainingSeconds = current?.durationSeconds?.let { ((it * 1_000L - elapsed + 999L) / 1_000L).toInt() },
    )
}

/** Linear display-only interpolation within one verified planned time window. */
internal data class TimedProgressWindow(
    val startedMs: Long,
    val deadlineMs: Long,
    val startFraction: Float,
    val endFraction: Float,
) {
    fun fractionAt(nowMs: Long): Float {
        val elapsed = (nowMs - startedMs).coerceIn(0L, deadlineMs - startedMs)
        val ratio = elapsed.toDouble() / (deadlineMs - startedMs)
        return (startFraction + (endFraction - startFraction) * ratio).toFloat()
    }
}

internal fun timedProgressWindow(state: PerformanceState, timing: PerformancePhaseTiming?): TimedProgressWindow? {
    if (timing == null || timing.endedMs != null) return null
    val deadline = timing.deadlineMs ?: return null
    if (deadline <= timing.startedMs) return null
    val matches = when (state) {
        is PerformanceState.Preparing -> timing.round == state.round && timing.phase == PerformanceTimedPhase.PREPARATION
        is PerformanceState.Running -> timing.round == state.round && timing.phase == PerformanceTimedPhase.SAMPLING
        else -> false
    }
    if (!matches) return null
    return TimedProgressWindow(
        startedMs = timing.startedMs,
        deadlineMs = deadline,
        startFraction = performanceProgress(state, timing.round, timing, timing.startedMs).fraction,
        endFraction = performanceProgress(state, timing.round, timing, deadline).fraction,
    )
}

/** Time slots are instructions only; they do not certify gestures or split CPU evidence. */
internal data class GuidedCcStage(val number: Int, val secondsLeft: Int)

internal fun guidedCcStage(state: PerformanceState, timing: PerformancePhaseTiming?, nowMs: Long): GuidedCcStage? {
    if (state !is PerformanceState.Running || state.scenario != PerformanceScenario.CONTROL_CENTER) return null
    val protocol = state.plan.protocol ?: return null
    val seconds = protocol.guidedCycleSeconds ?: return null
    if (seconds <= 0 || timing == null) return null
    if (timing.round != state.round || timing.phase != PerformanceTimedPhase.SAMPLING) return null
    val deadline = timing.deadlineMs ?: return null
    if (timing.durationSeconds != protocol.duration?.seconds || nowMs !in timing.startedMs until deadline) return null
    val slotMs = seconds * 1_000L
    val elapsed = nowMs - timing.startedMs
    val index = (elapsed / slotMs).toInt()
    if (index >= protocol.guidedCycles) return null
    return GuidedCcStage(index + 1, ((slotMs - elapsed % slotMs + 999L) / 1_000L).toInt())
}
