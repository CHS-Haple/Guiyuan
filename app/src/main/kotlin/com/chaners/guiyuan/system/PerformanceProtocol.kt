package com.chaners.guiyuan.system

import kotlinx.serialization.Serializable

@Serializable
internal enum class PerformanceScenario {
    IDLE_APP,
    IDLE_HOME,
    CONTROL_CENTER,
    FREE_REPRODUCTION,
    JANK_TRACE;

    /** The exploratory workload may continue while the app is in the background. */
    val requiresVisibleHost: Boolean get() = this == IDLE_APP || this == CONTROL_CENTER
    val exploratory: Boolean get() = this == FREE_REPRODUCTION || this == JANK_TRACE

    companion object {
        // Retired scenarios and protocol IDs remain readable in historical reports.
        val selectable = listOf(IDLE_APP, CONTROL_CENTER, FREE_REPRODUCTION)
        val historical = selectable + listOf(JANK_TRACE, IDLE_HOME)
    }
}

/** Immutable protocol definitions. A shorter window is a different workload, not an adjusted sample. */
@Serializable
internal enum class PerformanceProtocol(
    val id: String,
    val duration: PerformanceDuration?,
    val preparationSeconds: Int,
    val minimumTimeoutMs: Long,
    val guidedCycles: Int = 0,
) {
    APP_IDLE_60("APP-IDLE-60", PerformanceDuration.EXTENDED, 10, 0L),
    HOME_IDLE_15("HOME-IDLE-15", PerformanceDuration.QUICK, 5, 30_000L),
    HOME_IDLE_30("HOME-IDLE-30", PerformanceDuration.STANDARD, 5, 60_000L),
    HOME_IDLE_60("HOME-IDLE-60", PerformanceDuration.EXTENDED, 10, 120_000L),
    CC_30("CC-30", PerformanceDuration.STANDARD, 10, 60_000L, guidedCycles = 5),
    CC_APP_30("CC-APP-30", PerformanceDuration.STANDARD, 10, 60_000L, guidedCycles = 5),
    FREE_SCREEN_ON_60("FREE-SCREEN-ON-60", PerformanceDuration.EXTENDED, 10, 0L),
    JANK_TRACE_30("JANK-TRACE-30", PerformanceDuration.STANDARD, 10, 0L),
    // v5 workloads retain distinct identities; v4 values above remain readable in history.
    APP_IDLE_60_V5("APP-IDLE-60-V5", PerformanceDuration.EXTENDED, 5, 0L),
    CC_APP_30_V5("CC-APP-30-V5", PerformanceDuration.STANDARD, 3, 60_000L, guidedCycles = 5),
    FREE_SCREEN_ON_60_V5("FREE-SCREEN-ON-60-V5", PerformanceDuration.EXTENDED, 0, 0L),
    JANK_TRACE_30_V5("JANK-TRACE-30-V5", PerformanceDuration.STANDARD, 0, 0L),
    FREE_MANUAL_V6("FREE-MANUAL-V6", null, 0, 0L),
    FREE_MANUAL_V7("FREE-MANUAL-V7", null, 0, 0L),
    APP_IDLE_60_V8("APP-IDLE-60-V8", PerformanceDuration.EXTENDED, 5, 0L),
    CC_APP_30_V8("CC-APP-30-V8", PerformanceDuration.STANDARD, 3, 60_000L, guidedCycles = 5),
    ;

    val manual: Boolean get() = duration == null
    val allowsEnvironmentChanges: Boolean get() = this == FREE_MANUAL_V7
    val version: Int get() = when (this) {
        APP_IDLE_60_V8, CC_APP_30_V8 -> 8
        FREE_MANUAL_V7 -> 7
        FREE_MANUAL_V6 -> 6
        else -> VERSION
    }
    val guidedCycleSeconds: Int? get() = if (guidedCycles > 0) duration?.seconds?.div(guidedCycles) else null

    companion object {
        const val VERSION = 5
    }
}

@Serializable
internal enum class PerformanceMode(val rounds: Int) { QUICK(1), STANDARD(3) }

@Serializable
internal data class PerformancePlan(
    val scenario: PerformanceScenario,
    val protocol: PerformanceProtocol?,
    val screenOffTimeoutMs: Long?,
    val mode: PerformanceMode,
    val systemTrace: Boolean = false,
) {
    val requestsTrace: Boolean get() = systemTrace || scenario == PerformanceScenario.JANK_TRACE
    val recordsPowerChanges: Boolean get() = protocol?.allowsEnvironmentChanges == true ||
        (protocol?.version == 8 && mode == PerformanceMode.QUICK)

    fun recordsEnvironmentChange(reason: PerformanceInterruption): Boolean =
        (protocol?.allowsEnvironmentChanges == true && reason.isObservableEnvironmentChange) ||
            (recordsPowerChanges && (reason == PerformanceInterruption.CHARGING_CHANGED || reason == PerformanceInterruption.POWER_MODE_CHANGED))
}

internal fun planPerformance(
    scenario: PerformanceScenario,
    timeoutMs: Long?,
    mode: PerformanceMode = if (scenario == PerformanceScenario.IDLE_APP) PerformanceMode.STANDARD else PerformanceMode.QUICK,
    systemTrace: Boolean = false,
): PerformancePlan {
    val timeout = timeoutMs?.takeIf { it > 0L }
    val protocol = when (scenario) {
        PerformanceScenario.IDLE_APP -> PerformanceProtocol.APP_IDLE_60_V8
        PerformanceScenario.IDLE_HOME -> null
        PerformanceScenario.FREE_REPRODUCTION -> PerformanceProtocol.FREE_MANUAL_V7
        PerformanceScenario.JANK_TRACE -> PerformanceProtocol.JANK_TRACE_30_V5
        PerformanceScenario.CONTROL_CENTER -> PerformanceProtocol.CC_APP_30_V8.takeIf {
            timeout != null && timeout >= it.minimumTimeoutMs
        }
    }
    return PerformancePlan(scenario, protocol, timeout, if (scenario == PerformanceScenario.IDLE_APP) mode else PerformanceMode.QUICK, systemTrace)
}

@Serializable
internal enum class PerformanceInterruption {
    SCREEN_NONINTERACTIVE,
    SCENE_LEFT,
    MONITOR_UNAVAILABLE,
    PLAN_CHANGED,
    PROTOCOL_UNAVAILABLE,
    ENVIRONMENT_CHANGED,
    ENVIRONMENT_UNAVAILABLE,
    PROCESS_CHANGED,
    RUNTIME_CHANGED,
    CHARGING_CHANGED,
    POWER_MODE_CHANGED,
    ORIENTATION_CHANGED,
    CONFIGURATION_CHANGED,
    WINDOW_FOCUS_LOST,
    THERMAL_LIMIT,
    HOME_LAUNCH_FAILED,
    HOST_STILL_VISIBLE,
    HOST_RETURNED,
    MODULE_CONNECTION_LOST,
    BACKGROUND_UNAVAILABLE,
}

/** Existing finite observations that are workload input, not capture failure, in free reproduction. */
internal val PerformanceInterruption.isObservableEnvironmentChange: Boolean
    get() = when (this) {
        PerformanceInterruption.CHARGING_CHANGED,
        PerformanceInterruption.POWER_MODE_CHANGED,
        PerformanceInterruption.ORIENTATION_CHANGED,
        PerformanceInterruption.CONFIGURATION_CHANGED -> true
        else -> false
    }
