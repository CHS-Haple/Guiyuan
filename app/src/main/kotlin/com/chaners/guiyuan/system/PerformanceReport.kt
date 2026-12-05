package com.chaners.guiyuan.system

import com.chaners.guiyuan.BuildConfig
import java.time.OffsetDateTime
import java.util.Locale

internal data class PerformanceReportContext(
    val startedAt: String,
    val device: RuntimeEnv? = null,
    val endedAt: String? = null,
)

internal data class PerformanceResultSnapshot(val state: PerformanceState, val reportContext: PerformanceReportContext?)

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
    ): String = buildString {
        appendLine("Guiyuan Performance Report")
        appendLine()
        appendLine("[App]")
        appendLine("version=${BuildConfig.VERSION_NAME}")
        appendLine("installedAppBuild=$appBuild")
        appendLine("package=${BuildConfig.APPLICATION_ID}")
        appendLine("channel=${BuildConfig.BUILD_CHANNEL}")
        appendLine()
        appendDevice(reportContext)
        appendLine("[Scope]")
        appendLine("testStartedAt=${reportContext?.startedAt ?: "unavailable"}")
        appendLine("testEndedAt=${reportContext?.endedAt ?: "unavailable"}")
        val rounds = when (state) {
            is PerformanceState.Finished -> state.rounds
            is PerformanceState.Interrupted -> state.rounds
            is PerformanceState.Cancelled -> state.rounds
            else -> error("Only terminal reports are supported")
        }
        appendSessionScope(state, rounds.size)
        appendProtocol(state.plan)
        rounds.forEachIndexed { index, round -> appendRound(index + 1, round) }
        appendRepeatability(state, rounds)
        appendLimitations()
        appendLine()
        appendLine("[Report]")
        appendLine("schemaVersion=5")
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
        appendLine("guiyuanExclusiveAttribution=false")
        appendLine("batteryEnergyMeasured=false")
    }

    private fun StringBuilder.appendProtocol(plan: PerformancePlan) {
        val protocol = requireNotNull(plan.protocol)
        appendLine("requestedDurationSeconds=${protocol.duration.seconds}")
        appendLine("scenario=${plan.scenario.name}")
        appendLine("protocolId=${protocol.id}")
        appendLine("protocolVersion=${PerformanceProtocol.VERSION}")
        appendLine("screenOffTimeoutMs=${plan.screenOffTimeoutMs ?: "unknown"}")
        appendLine("keepScreenOnPolicy=${if (plan.scenario == PerformanceScenario.IDLE_APP) "view" else "system"}")
        appendLine("screenStateObservation=interactive-and-screen-off-event")
        appendLine("interruptionPolicy=screenOff,charging,powerSave,orientation,appConfig")
        appendLine("appIdleWindowFocusPolicy=${plan.scenario == PerformanceScenario.IDLE_APP}")
        appendLine("automationMode=${if (plan.scenario == PerformanceScenario.IDLE_APP) "app-static" else "home-request-guided"}")
        appendLine("scenarioVerified=false")
        appendLine("homeNavigationPolicy=${plan.scenario != PerformanceScenario.IDLE_APP}")
        appendLine("externalHostHiddenRequired=${plan.scenario != PerformanceScenario.IDLE_APP}")
        appendLine("externalHostVisibilityIsNotSceneVerification=true")
        appendLine("preparationSeconds=${protocol.preparationSeconds}")
        if (protocol.guidedCycles > 0) {
            appendLine("plannedGuidedCycles=${protocol.guidedCycles}")
            appendLine("plannedGuidedCycleSeconds=${protocol.guidedCycleSeconds}")
            appendLine("guidedCyclesObserved=unavailable")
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

    private fun StringBuilder.appendRound(index: Int, round: PerformanceRound) {
        appendLine("[Round $index]")
        appendLine("roundIssue=${round.issue?.name ?: "none-detected"}")
        appendLine("roundCpuCountersAvailable=${round.outcome is CpuOutcome.Measured}")
        appendLine("roundEndpointConditionsMatched=${round.endpointConditionsMatched ?: "unknown"}")
        appendLine("appConfigEndpointsMatched=${round.configMatched ?: "unknown"}")
        appendLine("environmentBefore=${round.before ?: "unknown"}")
        appendLine("environmentAfter=${round.after ?: "unknown"}")
        val module = (round.activity as? ModuleActivityOutcome.Measured)?.value
        appendLine("systemUiRuntimeBuild=${module?.runtimeBuild ?: "unverified"}")
        appendLine("systemUiModuleGeneration=${module?.runtimeSessionId ?: "unverified"}")
        when (val outcome = round.outcome) {
            is CpuOutcome.Unavailable -> {
                appendLine("status=unavailable")
                appendLine("reason=${outcome.reason.name}")
            }
            is CpuOutcome.Measured -> appendSample(outcome.value)
        }
        appendActivity(round.activity)
        val cpu = (round.outcome as? CpuOutcome.Measured)?.value
        val activity = (round.activity as? ModuleActivityOutcome.Measured)?.value?.summary
        val overlap = measuredWindowOverlap(cpu, activity)
        appendLine("cpuModuleWindowOverlapMs=${overlap ?: "unavailable"}")
        appendLine("cpuModuleWindowsInterchangeable=false")
    }

    private fun StringBuilder.appendActivity(activity: ModuleActivityOutcome) {
        appendLine("[Guiyuan runtime activity]")
        when (activity) {
            is ModuleActivityOutcome.Unavailable -> {
                appendLine("activityStatus=unavailable")
                appendLine("activityReason=${activity.reason.name}")
            }
            is ModuleActivityOutcome.Measured -> {
                val summary = activity.value.summary
                appendLine("activityStatus=measured")
                appendLine("activityRequestToken=${summary.token}")
                appendLine("activityObservedFromElapsedMs=${summary.observedFromElapsedMs}")
                appendLine("activityObservedUntilElapsedMs=${summary.observedUntilElapsedMs}")
                appendLine("modelEvaluations=${summary.modelEvaluations}")
                appendLine("modelChanges=${summary.modelChanges}")
                appendLine("redrawRequests=${summary.redrawRequests}")
                appendLine("completedDraws=${summary.completedDraws}")
                appendLine("ccVisibilityReceipts=${summary.ccVisibility?.receipts ?: "unavailable"}")
                appendLine("ccVisibleHiddenPairs=${summary.ccVisibility?.visibleHiddenPairs ?: "unavailable"}")
                appendLine("ccVisibilityPairsAreNotFullExpansionProof=true")
                val counts = mapOf(
                    "modelEvaluationsPerSecond" to summary.modelEvaluations,
                    "modelChangesPerSecond" to summary.modelChanges,
                    "redrawRequestsPerSecond" to summary.redrawRequests,
                    "completedDrawsPerSecond" to summary.completedDraws,
                )
                counts.forEach { (key, count) ->
                    val rate = activityRate(count, summary.observedFromElapsedMs, summary.observedUntilElapsedMs)
                    appendLine("$key=${rate?.toReportDecimal() ?: "unavailable"}")
                }
            }
        }
    }

    private fun StringBuilder.appendSample(sample: CpuMeasurement) {
        appendLine("[SystemUI]")
        appendLine("status=measured")
        appendLine("pid=${sample.pid}")
        appendLine("processStartTicks=${sample.startTicks}")
        appendLine("actualWindowMs=${sample.elapsedMs}")
        appendLine("cpuStartElapsedMs=${sample.startElapsedMs ?: "unavailable"}")
        appendLine("cpuEndElapsedMs=${sample.endElapsedMs ?: "unavailable"}")
        appendLine("endpointReadUncertaintyMs=${sample.readUncertaintyMs}")
        appendLine("processCpuMs=${sample.processCpuMs ?: "unavailable"}")
        appendLine("singleCoreEquivalentPercent=${sample.coreEquivalentPercent?.toReportDecimal() ?: "unavailable"}")
        appendLine("allCoreCpuTimeSharePercent=${sample.cpuSharePercent.toReportDecimal()}")
        appendLine("rssBeforeBytes=${sample.rssBeforeBytes ?: "unavailable"}")
        appendLine("rssAfterBytes=${sample.rssAfterBytes ?: "unavailable"}")
        appendLine("threadsBefore=${sample.threadsBefore ?: "unavailable"}")
        appendLine("threadsAfter=${sample.threadsAfter ?: "unavailable"}")
    }

    private fun Double.toReportDecimal(): String = String.format(Locale.ROOT, "%.4f", this)
}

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
