package com.chaners.guiyuan.system

import kotlinx.serialization.Serializable

import com.chaners.guiyuan.BuildConfig
import java.time.OffsetDateTime
import java.util.Locale
import java.util.UUID

@Serializable
internal data class PerformanceReportContext(
    val startedAt: String,
    val device: RuntimeEnv? = null,
    val endedAt: String? = null,
    val elapsedMs: Long? = null,
    val appIdentity: PerformanceAppIdentity? = null,
    val protocolVersion: Int? = null,
    val capturedReport: String? = null,
    val appConfigFingerprint: String? = null,
)

@Serializable
internal data class PerformanceAppIdentity(
    val version: String,
    val build: String,
    val packageName: String,
    val channel: String,
) {
    companion object {
        fun current() = PerformanceAppIdentity(
            BuildConfig.VERSION_NAME, BuildConfig.BUILD_ID, BuildConfig.APPLICATION_ID, BuildConfig.BUILD_CHANNEL,
        )
    }
}

@Serializable
internal data class PerformanceResultSnapshot(
    val state: PerformanceState,
    val reportContext: PerformanceReportContext?,
    val id: String = UUID.randomUUID().toString(),
)

/** Serializes a completed sample; does not re-run measurements or infer runtime Build identity. */
internal object PerformanceReport {
    fun fileName(now: OffsetDateTime = OffsetDateTime.now()): String =
        ReportFiles.fileName(ReportKind.PERFORMANCE, now)

    fun canExport(state: PerformanceState): Boolean {
        if (state.plan.protocol == null) return false
        return when (state) {
            is PerformanceState.Finished -> true
            is PerformanceState.Cancelled -> state.rounds.isNotEmpty()
            is PerformanceState.Interrupted -> state.rounds.isNotEmpty()
            else -> false
        }
    }

    fun build(
        state: PerformanceState,
        generatedAt: String = OffsetDateTime.now().toString(),
        appBuild: String = BuildConfig.BUILD_ID,
        reportContext: PerformanceReportContext? = null,
    ): String = reportContext?.capturedReport ?: buildString {
        val identity = reportContext?.appIdentity
        appendLine("Guiyuan Performance Report")
        appendLine()
        appendLine("[App]")
        appendLine("version=${identity?.version ?: BuildConfig.VERSION_NAME}")
        appendLine("installedAppBuild=${identity?.build ?: appBuild}")
        appendLine("package=${identity?.packageName ?: BuildConfig.APPLICATION_ID}")
        appendLine("channel=${identity?.channel ?: BuildConfig.BUILD_CHANNEL}")
        appendLine()
        appendDevice(reportContext)
        appendLine("[Scope]")
        appendLine("testStartedAt=${reportContext?.startedAt ?: "unavailable"}")
        appendLine("testEndedAt=${reportContext?.endedAt ?: "unavailable"}")
        appendLine("testElapsedMs=${reportContext?.elapsedMs ?: "unavailable"}")
        appendLine("appConfigFingerprint=${reportContext?.appConfigFingerprint ?: "unavailable"}")
        val rounds = when (state) {
            is PerformanceState.Finished -> state.rounds
            is PerformanceState.Interrupted -> state.rounds
            is PerformanceState.Cancelled -> state.rounds
            else -> error("Only terminal reports are supported")
        }
        appendSessionScope(state, rounds.size)
        appendProtocol(state.plan, reportContext?.protocolVersion ?: state.plan.protocol?.version ?: PerformanceProtocol.VERSION)
        rounds.forEachIndexed { index, round -> appendRound(index + 1, round) }
        appendRepeatability(state, rounds)
        appendModuleFindings(state)
        appendLimitations()
        appendLine()
        appendLine("[Report]")
        appendLine("schemaVersion=6")
        appendLine("generatedAt=$generatedAt")
    }

    private fun StringBuilder.appendDevice(context: PerformanceReportContext?) {
        appendLine("[Device]")
        val device = context?.device
        appendLine("deviceSnapshotSource=${if (device != null) "test-start" else "unavailable"}")
        if (device != null) {
            appendLine("manufacturer=${device.manufacturer}")
            appendLine("name=${device.device}")
            appendLine("model=${device.model}")
            appendLine("device=${device.codename}")
            appendLine("android=${device.androidVersion}")
            appendLine("sdk=${device.sdk}")
            appendLine("os=${device.osVersion}")
            appendLine("systemUiVersion=${device.sysUiVersion}")
            appendLine("systemUiVersionCode=${device.sysUiVersionCode ?: "unknown"}")
        }
        appendLine()
    }

    private fun StringBuilder.appendSessionScope(state: PerformanceState, recordedRounds: Int) {
        appendLine("plannedRounds=${state.plan.mode.rounds}")
        appendLine("recordedRounds=$recordedRounds")
        appendLine("terminalState=${when (state) {
            is PerformanceState.Finished -> "finished"
            is PerformanceState.Interrupted -> "interrupted"
            else -> "cancelled"
        }}")
        if (state is PerformanceState.Interrupted) appendLine("interruption=${state.reason.name}")
        appendLine("target=whole-SystemUI-process")
        appendLine("modulePathTarget=selected-Guiyuan-owned-boundaries")
        appendLine("guiyuanExclusiveAttribution=false")
        appendLine("batteryEnergyMeasured=false")
    }

    private fun StringBuilder.appendProtocol(plan: PerformancePlan, protocolVersion: Int) {
        val protocol = requireNotNull(plan.protocol)
        val legacyExternal = plan.scenario == PerformanceScenario.IDLE_HOME || protocol == PerformanceProtocol.CC_30
        val exploratory = plan.scenario.exploratory
        appendLine("requestedDurationSeconds=${protocol.duration?.seconds ?: "not-applicable"}")
        if (protocol.manual) appendLine("completionPolicy=user")
        appendLine("scenario=${plan.scenario.name}")
        appendLine("protocolId=${protocol.id}")
        appendLine("protocolVersion=$protocolVersion")
        appendLine("screenOffTimeoutMs=${plan.screenOffTimeoutMs ?: "unknown"}")
        appendLine("keepScreenOnPolicy=${if (legacyExternal || exploratory) "system" else "view"}")
        appendLine("screenStateObservation=interactive-and-screen-off-event")
        appendEnvironmentPolicy(plan, protocol)
        appendLine("appIdleWindowFocusPolicy=${plan.scenario == PerformanceScenario.IDLE_APP}")
        appendLine("automationMode=${when {
            plan.scenario == PerformanceScenario.JANK_TRACE -> "user-trace-reproduction"
            exploratory -> "user-reproduction"
            legacyExternal -> "home-request-guided"
            plan.scenario == PerformanceScenario.IDLE_APP -> "app-static"
            else -> "app-guided"
        }}")
        if (exploratory) {
            appendLine("externalScreenOnAllowed=true")
            appendLine("backgroundProcessSurvivalGuaranteed=false")
            appendLine("moduleEvidenceMayBeIndependentOfCpuWindow=true")
            appendLine("exploratoryWorkloadComparable=false")
        }
        appendTracePolicy(plan, protocol)
        appendLine("scenarioVerified=false")
        appendLine("homeNavigationPolicy=$legacyExternal")
        appendLine("externalHostHiddenRequired=$legacyExternal")
        appendLine("externalHostVisibilityIsNotSceneVerification=true")
        appendLine("preparationSeconds=${protocol.preparationSeconds}")
        if (protocol.guidedCycles > 0) {
            appendLine("plannedGuidedCycles=${protocol.guidedCycles}")
            appendLine("plannedGuidedCycleSeconds=${protocol.guidedCycleSeconds}")
            appendLine("guidedCyclesObserved=unavailable")
        }
    }

    private fun StringBuilder.appendEnvironmentPolicy(plan: PerformancePlan, protocol: PerformanceProtocol) {
        if (protocol.allowsEnvironmentChanges) {
            appendLine("interruptionPolicy=screenOff,captureAvailability")
            appendLine("allowedEnvironmentChanges=charging,powerSave,orientation,appConfig")
            appendLine("environmentChangeEvidence=distinct-observed-event-types-before-collection")
        } else if (plan.recordsPowerChanges) {
            appendLine("interruptionPolicy=screenOff,orientation,appConfig")
            appendLine("allowedEnvironmentChanges=charging,powerSave")
            appendLine("environmentChangeEvidence=distinct-observed-event-types-before-collection")
        } else {
            appendLine("interruptionPolicy=screenOff,charging,powerSave,orientation,appConfig")
        }
    }

    private fun StringBuilder.appendTracePolicy(plan: PerformancePlan, protocol: PerformanceProtocol) {
        appendLine("requestedPerfettoTrace=${plan.requestsTrace}")
        if (plan.requestsTrace) {
            if (plan.scenario == PerformanceScenario.JANK_TRACE) {
                appendLine("requestedPerfettoDurationMs=${PerfettoTraceCapture.DURATION_MS}")
            } else {
                appendLine("traceCompletionPolicy=sample-boundary-or-native-limit")
                appendLine("traceNativeLimitMs=${PerfettoTraceCapture.nativeLimitMs(protocol.duration)}")
                appendLine("traceFileLimitBytes=${PerfettoTraceCapture.MAX_BYTES}")
            }
            appendLine("traceRawFileExportIsSeparateFromTextReport=true")
            appendLine("traceSamplingMayAffectSystemPerformance=true")
        }
    }

    private fun StringBuilder.appendRepeatability(state: PerformanceState, rounds: List<PerformanceRound>) {
        val stats = if (state is PerformanceState.Finished) cpuRepeatability(state.plan, rounds) else null
        appendLine("[Repeatability]")
        appendLine("strictComparisonVerified=false")
        appendLine("environmentObservation=endpoints-and-selected-events")
        appendLine("observationBoundary=cpu-endpoint-and-module-completion-grace-before-log-read")
        appendLine("batteryTemperatureRecordedNotControlled=true")
        appendLine("appConfigEvidence=app-endpoints-and-change-callback-not-runtime-confirmation")
        appendLine("cpuMedianPercent=${stats?.median?.toReportDecimal() ?: "unavailable"}")
        appendLine("cpuMinPercent=${stats?.min?.toReportDecimal() ?: "unavailable"}")
        appendLine("cpuMaxPercent=${stats?.max?.toReportDecimal() ?: "unavailable"}")
    }

    private fun StringBuilder.appendLimitations() {
        appendLine("[Limitations]")
        appendLine("cpuTimesAreProcessCountersNotEnergy")
        appendLine("rssIsAnEndpointSnapshotNotALeakMeasurement")
        appendLine("moduleActivityCountsNotCpuEnergyOrFrameTime")
        appendLine("noScreenOffWakeupOrAodEnergyClaims")
    }

}

internal fun Double.toReportDecimal(): String = String.format(Locale.ROOT, "%.4f", this)

/** Nominal midpoint intersection only, not a claim that endpoint reads are atomic. */
internal fun measuredWindowOverlap(
    cpu: CpuMeasurement?,
    activity: com.chaners.guiyuan.performance.ActivitySummary?,
): Long? {
    val start = cpu?.startElapsedMs ?: return null
    val end = cpu.endElapsedMs ?: return null
    val observed = activity ?: return null
    if (start < 0L || end <= start || observed.observedFromElapsedMs < 0L ||
        observed.observedUntilElapsedMs <= observed.observedFromElapsedMs) return null
    return (minOf(end, observed.observedUntilElapsedMs) - maxOf(start, observed.observedFromElapsedMs)).coerceAtLeast(0L)
}

private fun StringBuilder.appendModuleFindings(state: PerformanceState) {
    appendLine("[Module findings]")
    val findings = performanceFindings(state)
    appendLine("findingsScope=${if (state.scenario.exploratory) "completed-same-generation-module-window" else "completed-same-generation-overlapping-windows"}")
    appendLine("findingsObservedRounds=${findings?.observedRounds ?: "unavailable"}")
    appendFindingPath("model", findings?.model)
    appendFindingPath("draw", findings?.draw)
    appendLine("avoidedVisibilityInvalidations=${findings?.avoidedVisibilityInvalidations ?: "unavailable"}")
    appendLine("findingsAreNotFrameTimeOrSavedCpu=true")
}

private fun StringBuilder.appendFindingPath(prefix: String, path: ModulePathFinding?) {
    appendLine("${prefix}ObservedSamples=${path?.samples ?: "unavailable"}")
    appendLine("${prefix}TotalObservedNs=${path?.totalNs ?: "unavailable"}")
    appendLine("${prefix}LongestObservedNs=${path?.takeIf { it.samples > 0L }?.longestNs ?: "unavailable"}")
}
