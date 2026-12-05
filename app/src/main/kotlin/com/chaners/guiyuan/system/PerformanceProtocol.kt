package com.chaners.guiyuan.system

import kotlinx.serialization.Serializable

@Serializable
internal enum class PerformanceScenario {
    IDLE_APP,
    IDLE_HOME,
    CONTROL_CENTER,
}

/** Immutable protocol definitions. A shorter window is a different workload, not an adjusted sample. */
@Serializable
internal enum class PerformanceProtocol(
    val id: String,
    val duration: PerformanceDuration,
    val preparationSeconds: Int,
    val minimumTimeoutMs: Long,
    val guidedCycles: Int = 0,
) {
    APP_IDLE_60("APP-IDLE-60", PerformanceDuration.EXTENDED, 10, 0L),
    HOME_IDLE_15("HOME-IDLE-15", PerformanceDuration.QUICK, 5, 30_000L),
    HOME_IDLE_30("HOME-IDLE-30", PerformanceDuration.STANDARD, 5, 60_000L),
    HOME_IDLE_60("HOME-IDLE-60", PerformanceDuration.EXTENDED, 10, 120_000L),
    CC_30("CC-30", PerformanceDuration.STANDARD, 10, 60_000L, guidedCycles = 5),
    ;

    val guidedCycleSeconds: Int? get() = if (guidedCycles > 0) duration.seconds / guidedCycles else null

    companion object {
        const val VERSION = 3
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
)

internal fun planPerformance(
    scenario: PerformanceScenario,
    timeoutMs: Long?,
    mode: PerformanceMode = if (scenario == PerformanceScenario.IDLE_APP) PerformanceMode.STANDARD else PerformanceMode.QUICK,
): PerformancePlan {
    val timeout = timeoutMs?.takeIf { it > 0L }
    val protocol = when (scenario) {
        PerformanceScenario.IDLE_APP -> PerformanceProtocol.APP_IDLE_60
        PerformanceScenario.IDLE_HOME -> listOf(
            PerformanceProtocol.HOME_IDLE_60,
            PerformanceProtocol.HOME_IDLE_30,
            PerformanceProtocol.HOME_IDLE_15,
        ).firstOrNull { timeout != null && timeout >= it.minimumTimeoutMs }
        PerformanceScenario.CONTROL_CENTER -> PerformanceProtocol.CC_30.takeIf {
            timeout != null && timeout >= it.minimumTimeoutMs
        }
    }
    return PerformancePlan(scenario, protocol, timeout, if (scenario == PerformanceScenario.IDLE_APP) mode else PerformanceMode.QUICK)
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
}
