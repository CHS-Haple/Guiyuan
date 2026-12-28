package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.ActivityTimingBands
import com.chaners.guiyuan.performance.ModelField
import com.chaners.guiyuan.performance.ModelLocationEvidence
import com.chaners.guiyuan.performance.ModelSurface

internal fun StringBuilder.appendRound(index: Int, round: PerformanceRound) {
    appendLine("[Round $index]")
    appendLine("roundIssue=${round.issue?.name ?: "none-detected"}")
    appendLine("roundCpuCountersAvailable=${round.outcome is CpuOutcome.Measured}")
    appendLine("roundEndpointConditionsMatched=${round.endpointConditionsMatched ?: "unknown"}")
    appendLine("appConfigEndpointsMatched=${round.configMatched ?: "unknown"}")
    round.observedEnvironmentChanges?.let { changes ->
        appendLine("observedEnvironmentChanges=${changes.joinToString(",") { it.name }.ifEmpty { "none-observed" }}")
    }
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
    appendLifecycleStages(module?.lifecycleStages)
    appendTraceReceipt(round.trace)
    val cpu = (round.outcome as? CpuOutcome.Measured)?.value
    val activity = (round.activity as? ModuleActivityOutcome.Measured)?.value?.summary
    val overlap = measuredWindowOverlap(cpu, activity)
    appendLine("cpuModuleWindowOverlapMs=${overlap ?: "unavailable"}")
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
            appendLine("modelLocationSurfacesV1=${ModelSurface.entries.joinToString(",") { it.name }}")
            appendLine("modelLocationFieldsV1=${ModelField.entries.joinToString(",") { it.name }}")
            val locations = summary.modelLocations?.takeIf { it.valid(summary.modelChanges) }
            appendLine("${ModelLocationEvidence.FIELD}=${locations?.encode(summary.modelChanges) ?: "unavailable"}")
            appendLine("modelLocationLocatedChanges=${locations?.surfaceCounts?.sum() ?: "unavailable"}")
            appendLine("modelLocationScope=changed-Home-CC-Keyguard-AOD-render-models-not-callback-causes")
            appendLine("redrawRequests=${summary.redrawRequests}")
            appendLine("completedDraws=${summary.completedDraws}")
            val relationships = activityRelationships(summary)
            appendLine("modelChangePercent=${relationships.modelChangePercent?.toReportDecimal() ?: "unavailable"}")
            appendLine("drawsPerRedrawRequest=${relationships.drawsPerRequest?.toReportDecimal() ?: "unavailable"}")
            appendLine("activityRelationshipsNotWasteMeasurements=true")
            appendLine("pathTimingMeasurement=elapsed-not-cpu-or-frame-latency")
            appendLine("pathTimingBandsV1LowerBoundsNs=${ActivityTimingBands.lowerBoundsNsCsv}")
            appendPathTiming("model", summary.modelTiming)
            appendPathTiming("draw", summary.drawTiming)
            appendLine("ccVisibilityReceipts=${summary.ccVisibility?.receipts ?: "unavailable"}")
            appendLine("ccVisibleHiddenPairs=${summary.ccVisibility?.visibleHiddenPairs ?: "unavailable"}")
            appendAdditionalActivityEvidence(summary)
            appendStateReceipts(summary.stateReceipts)
            appendStatePathTiming(summary)
            appendSlowPaths(summary)
            appendOwnedWorkTiming(summary.ownedWorkTiming)
            appendOwnedActivity(summary.ownedActivity)
            appendDispatchTiming(summary.dispatchTiming)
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

/** Optional evidence is grouped separately so older report readers keep the original layout. */
private fun StringBuilder.appendAdditionalActivityEvidence(summary: ActivitySummary) {
    val redraw = summary.redrawEvidence
    appendLine("redrawSourceModel=${redraw?.model ?: "unavailable"}")
    appendLine("redrawSourceTint=${redraw?.tint ?: "unavailable"}")
    appendLine("redrawSourceVisual=${redraw?.visual ?: "unavailable"}")
    appendLine("redrawSourceViewport=${redraw?.viewport ?: "unavailable"}")
    appendLine("redrawSourceOther=${redraw?.other ?: "unavailable"}")
    appendLine("redrawDirectTransition=${redraw?.nativeTransition ?: "unavailable"}")
    appendLine("redrawVisibilityRevealed=${redraw?.visibilityRevealed ?: "unavailable"}")
    appendLine("redrawVisibilityRedundant=${redraw?.redundantVisible ?: "unavailable"}")
    appendLine("redrawSourcesAreRequestsNotFrames=true")
    appendLine("ccNativeFractionReceipts=${summary.ccExpansionEvidence?.fractionReceipts ?: "unavailable"}")
    appendLine("ccFullRangeVisibleHiddenPairs=${summary.ccExpansionEvidence?.fullRangeVisibleHiddenPairs ?: "unavailable"}")
    appendLine("ccFullRangeRequiresNearFullNearZeroAndHidden=true")
    appendLine("ccFullRangeDoesNotVerifyGuidedTiming=true")
    appendLine("ccVisibilityPairsAreNotFullExpansionProof=true")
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

private fun StringBuilder.appendLifecycleStages(stages: List<PerformanceLifecycleStage>?) {
    appendLine("[Recent module lifecycle]")
    if (stages == null) {
        appendLine("lifecycleStageCount=unavailable")
        return
    }
    appendLine("lifecycleScope=retained-returned-stages-of-observed-generation")
    appendLine("lifecycleMayPrecedeCapture=true")
    appendLine("lifecycleReturnedIsNotHookSuccess=true")
    appendLine("lifecycleNotWholeProcessStartup=true")
    appendLine("lifecycleElapsedIncludesWaitAndSynchronousCallbacks=true")
    appendLine("lifecycleSandboxBindRequestMayPostToMain=true")
    appendLine("lifecycleStageCount=${stages.size}")
    appendLine("lifecycleStageFields=stage,startedBootNs,durationNs,linuxTid")
    stages.forEach { stage ->
        appendLine("lifecycleStage=${stage.stage},${stage.startedBootNs},${stage.durationNs},${stage.linuxTid}")
    }
}
