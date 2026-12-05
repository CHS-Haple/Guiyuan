package com.chaners.guiyuan.system

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

@Serializable
internal sealed interface PerformanceState {
    val plan: PerformancePlan
    val scenario: PerformanceScenario get() = plan.scenario

    @Serializable
    @SerialName("idle")
    data class Idle(override val plan: PerformancePlan) : PerformanceState
    @Serializable
    @SerialName("preparing")
    data class Preparing(override val plan: PerformancePlan, val round: Int = 1) : PerformanceState
    @Serializable
    @SerialName("running")
    data class Running(override val plan: PerformancePlan, val round: Int = 1) : PerformanceState
    @Serializable
    @SerialName("collecting")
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
    @Serializable
    @SerialName("cancelling")
    data class Cancelling(override val plan: PerformancePlan, val reason: PerformanceInterruption? = null) : PerformanceState
    @Serializable
    @SerialName("cancelled")
    data class Cancelled(override val plan: PerformancePlan, val rounds: List<PerformanceRound> = emptyList()) : PerformanceState
    @Serializable
    @SerialName("interrupted")
    data class Interrupted(override val plan: PerformancePlan, val reason: PerformanceInterruption, val rounds: List<PerformanceRound> = emptyList()) : PerformanceState
    @Serializable
    @SerialName("finished")
    data class Finished(
        override val plan: PerformancePlan,
        val rounds: List<PerformanceRound>,
    ) : PerformanceState
}
