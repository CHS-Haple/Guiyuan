package com.chaners.guiyuan.system

import com.chaners.guiyuan.BuildConfig
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Serializes a completed sample; does not re-run measurements or infer runtime Build identity. */
internal object PerformanceReport {
    private val fileStamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)

    fun fileName(now: OffsetDateTime = OffsetDateTime.now()): String =
        "Guiyuan-Performance-${BuildConfig.BUILD_ID}-${now.format(fileStamp)}.txt"

    fun build(
        state: PerformanceState.Finished,
        generatedAt: String = OffsetDateTime.now().toString(),
        appBuild: String = BuildConfig.BUILD_ID,
    ): String = buildString {
        appendLine("Guiyuan Performance Report")
        appendLine("schemaVersion=3")
        appendLine("generatedAt=$generatedAt")
        appendLine("[Scope]")
        appendLine("installedAppBuild=$appBuild")
        val module = (state.activity as? ModuleActivityOutcome.Measured)?.value
        appendLine("systemUiRuntimeBuild=${module?.runtimeBuild ?: "unverified"}")
        appendLine("systemUiModuleGeneration=${module?.runtimeSessionId ?: "unverified"}")
        appendLine("target=whole-SystemUI-process")
        appendLine("guiyuanExclusiveAttribution=false")
        appendLine("batteryEnergyMeasured=false")
        val protocol = requireNotNull(state.plan.protocol)
        appendLine("requestedDurationSeconds=${protocol.duration.seconds}")
        appendLine("scenario=${state.scenario.name}")
        appendLine("protocolId=${protocol.id}")
        appendLine("protocolVersion=${PerformanceProtocol.VERSION}")
        appendLine("screenOffTimeoutMs=${state.plan.screenOffTimeoutMs ?: "unknown"}")
        appendLine("keepScreenOnPolicy=${if (state.scenario == PerformanceScenario.IDLE_APP) "view" else "system"}")
        appendLine("screenStateObservation=interactive-and-screen-off-event")
        appendLine("automationMode=${if (state.scenario == PerformanceScenario.IDLE_APP) "app-static" else "guided"}")
        appendLine("scenarioVerified=false")
        appendLine("preparationSeconds=${protocol.preparationSeconds}")
        when (val outcome = state.outcome) {
            is CpuOutcome.Unavailable -> {
                appendLine("status=unavailable")
                appendLine("reason=${outcome.reason.name}")
            }
            is CpuOutcome.Measured -> appendSample(outcome.value)
        }
        appendActivity(state.activity)
        appendLine("[Limitations]")
        appendLine("cpuTimesAreProcessCountersNotEnergy")
        appendLine("rssIsAnEndpointSnapshotNotALeakMeasurement")
        appendLine("moduleActivityCountsNotCpuEnergyOrFrameTime")
        appendLine("noScreenOffWakeupOrAodEnergyClaims")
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
            }
        }
    }

    private fun StringBuilder.appendSample(sample: CpuMeasurement) {
        appendLine("[SystemUI]")
        appendLine("status=measured")
        appendLine("pid=${sample.pid}")
        appendLine("processStartTicks=${sample.startTicks}")
        appendLine("actualWindowMs=${sample.elapsedMs}")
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
