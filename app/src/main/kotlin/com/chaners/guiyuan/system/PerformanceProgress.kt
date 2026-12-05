package com.chaners.guiyuan.system

internal enum class PerformanceTimedPhase { PREPARATION, SAMPLING }

/** Monotonic planned-window timing, never used as measurement evidence. */
internal data class PerformancePhaseTiming(
    val round: Int,
    val phase: PerformanceTimedPhase,
    val startedMs: Long,
    val durationSeconds: Int,
) {
    val deadlineMs: Long get() = startedMs + durationSeconds * 1_000L
    fun elapsedMs(nowMs: Long): Long = (nowMs - startedMs).coerceIn(0L, durationSeconds * 1_000L)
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
    val sampleMs = protocol.duration.seconds * 1_000L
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
        awaitingBoundary = current != null && nowMs >= current.deadlineMs,
        phaseRemainingSeconds = current?.let { ((it.durationSeconds * 1_000L - elapsed + 999L) / 1_000L).toInt() },
    )
}
