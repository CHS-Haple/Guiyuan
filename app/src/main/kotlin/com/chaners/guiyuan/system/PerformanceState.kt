package com.chaners.guiyuan.system

internal sealed interface PerformanceState {
    val plan: PerformancePlan
    val scenario: PerformanceScenario get() = plan.scenario

    data class Idle(override val plan: PerformancePlan) : PerformanceState
    data class Preparing(override val plan: PerformancePlan, val round: Int = 1) : PerformanceState
    data class Running(override val plan: PerformancePlan, val round: Int = 1) : PerformanceState
    data class Collecting(
        override val plan: PerformancePlan,
        val round: Int,
        val stopAfterRound: Boolean = false,
        val reason: PerformanceInterruption? = null,
    ) : PerformanceState {
        fun stopNext(reason: PerformanceInterruption?): Collecting =
            if (round >= plan.mode.rounds || stopAfterRound) this
            else copy(stopAfterRound = true, reason = reason)
    }
    data class Cancelling(override val plan: PerformancePlan, val reason: PerformanceInterruption? = null) : PerformanceState
    data class Cancelled(override val plan: PerformancePlan, val rounds: List<PerformanceRound> = emptyList()) : PerformanceState
    data class Interrupted(override val plan: PerformancePlan, val reason: PerformanceInterruption, val rounds: List<PerformanceRound> = emptyList()) : PerformanceState
    data class Finished(
        override val plan: PerformancePlan,
        val rounds: List<PerformanceRound>,
    ) : PerformanceState
}
