package com.chaners.guiyuan.system

import com.chaners.guiyuan.settings.RuntimeSnapshot

/** Read-only checks; the session remains the sole owner of state transitions. */
internal class PerformanceSessionChecks(private val environment: PerformanceSessionEnvironment) {
    fun preflightIssue(plan: PerformancePlan, proposedPlan: () -> PerformancePlan): PerformanceInterruption? {
        if (plan != proposedPlan()) return PerformanceInterruption.PLAN_CHANGED
        if (plan.protocol == null) return PerformanceInterruption.PROTOCOL_UNAVAILABLE
        if (!environment.interactive()) return PerformanceInterruption.SCREEN_NONINTERACTIVE
        if (plan.mode != PerformanceMode.STANDARD) return null
        val observed = readConditions()
        return when {
            isThermallyBlocked(plan.mode, observed) -> PerformanceInterruption.THERMAL_LIMIT
            observed?.complete != true || readConfig() == null -> PerformanceInterruption.ENVIRONMENT_UNAVAILABLE
            else -> null
        }
    }

    fun readinessIssue(
        plan: PerformancePlan,
        proposedPlan: () -> PerformancePlan,
    ): PerformanceInterruption? = when {
        !environment.interactive() -> PerformanceInterruption.SCREEN_NONINTERACTIVE
        !sameExecutionPlan(plan, proposedPlan()) -> PerformanceInterruption.PLAN_CHANGED
        else -> null
    }

    // Screen timeout is not a free-reproduction admission condition while the screen stays on.
    private fun sameExecutionPlan(plan: PerformancePlan, proposed: PerformancePlan): Boolean =
        if (plan.protocol?.allowsEnvironmentChanges == true) {
            proposed.copy(screenOffTimeoutMs = plan.screenOffTimeoutMs) == plan
        } else {
            proposed == plan
        }

    fun checkRoundEnvironment(
        plan: PerformancePlan,
        first: PerformanceRound?,
        before: PerformanceConditions?,
        initialConfig: RuntimeSnapshot?,
        configBefore: RuntimeSnapshot?,
    ): PerformanceInterruption? = when {
        first == null && plan.mode == PerformanceMode.STANDARD && (before?.complete != true || configBefore == null) ->
            PerformanceInterruption.ENVIRONMENT_UNAVAILABLE
        first != null && (
            (before != null && first.before?.controlledInputsChangedFrom(before) == true) ||
                (initialConfig != null && configBefore != null && initialConfig != configBefore)
            ) -> PerformanceInterruption.ENVIRONMENT_CHANGED
        else -> null
    }

    fun isThermallyBlocked(mode: PerformanceMode, observed: PerformanceConditions?): Boolean =
        mode == PerformanceMode.STANDARD &&
            (observed?.thermalStatus ?: -1) >= android.os.PowerManager.THERMAL_STATUS_SEVERE

    fun readConditions(): PerformanceConditions? = try { environment.conditions() } catch (_: RuntimeException) { null }
    fun readConfig(): RuntimeSnapshot? = try { environment.config() } catch (_: RuntimeException) { null }
}
