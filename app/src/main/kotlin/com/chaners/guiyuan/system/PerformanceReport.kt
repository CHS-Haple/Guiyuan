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
        appendLine("schemaVersion=1")
        appendLine("generatedAt=$generatedAt")
        appendLine("[Scope]")
        appendLine("installedAppBuild=$appBuild")
        appendLine("systemUiRuntimeBuild=unverified")
        appendLine("systemUiModuleGeneration=unverified")
        appendLine("target=whole-SystemUI-process")
        appendLine("guiyuanExclusiveAttribution=false")
        appendLine("batteryEnergyMeasured=false")
        appendLine("requestedDurationSeconds=${state.duration.seconds}")
        when (val outcome = state.outcome) {
            is CpuOutcome.Unavailable -> {
                appendLine("status=unavailable")
                appendLine("reason=${outcome.reason.name}")
            }
            is CpuOutcome.Measured -> appendSample(outcome.value)
        }
        appendLine("[Limitations]")
        appendLine("cpuTimesAreProcessCountersNotEnergy")
        appendLine("rssIsAnEndpointSnapshotNotALeakMeasurement")
        appendLine("noModuleSpecificActivityOrFrameData")
        appendLine("noScreenOffWakeupOrAodEnergyClaims")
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
