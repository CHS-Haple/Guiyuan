package com.chaners.guiyuan.system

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
            appendLine("modelLocationSurfacesV1=HOME,CONTROL_CENTER,KEYGUARD,AOD")
            appendLine("modelLocationFieldsV1=INITIAL,BATTERY,CENTER,NETWORK_ACTIVITY,MOBILE_SIGNAL,SUBSCRIPTION,VPN,PREVIEW,OTHER")
            val locations = summary.modelLocations?.takeIf { it.valid(summary.modelChanges) }
            appendLine("${com.chaners.guiyuan.performance.ModelLocationEvidence.FIELD}=${locations?.encode(summary.modelChanges) ?: "unavailable"}")
            appendLine("modelLocationLocatedChanges=${locations?.surfaceCounts?.sum() ?: "unavailable"}")
            appendLine("modelLocationScope=changed-Home-CC-Keyguard-AOD-render-models-not-callback-causes")
            appendLine("redrawRequests=${summary.redrawRequests}")
            appendLine("completedDraws=${summary.completedDraws}")
            val relationships = activityRelationships(summary)
            appendLine("modelChangePercent=${relationships.modelChangePercent?.toReportDecimal() ?: "unavailable"}")
            appendLine("drawsPerRedrawRequest=${relationships.drawsPerRequest?.toReportDecimal() ?: "unavailable"}")
            appendLine("activityRelationshipsNotWasteMeasurements=true")
            appendLine("pathTimingMeasurement=elapsed-not-cpu-or-frame-latency")
            appendLine("pathTimingBandsV1LowerBoundsNs=0,1000000,4000000,8000000")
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
private fun StringBuilder.appendAdditionalActivityEvidence(summary: com.chaners.guiyuan.performance.ActivitySummary) {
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

private fun StringBuilder.appendPathTiming(prefix: String, timing: com.chaners.guiyuan.performance.ActivityPathTiming?) {
    appendLine("${prefix}TimingSamples=${timing?.samples ?: "unavailable"}")
    appendLine("${prefix}TimingTotalNs=${timing?.totalNs ?: "unavailable"}")
    appendLine("${prefix}TimingMeanNs=${timing?.meanNs?.toReportDecimal() ?: "unavailable"}")
    appendLine("${prefix}TimingMaxNs=${timing?.maxNs ?: "unavailable"}")
    appendLine("${prefix}TimingBandsV1=${timing?.verifiedBands()?.joinToString(",") ?: "unavailable"}")
}

private fun StringBuilder.appendStateReceipts(evidence: com.chaners.guiyuan.performance.StateReceiptEvidence?) {
    appendLine("stateReceiptScope=selected-completed-collector-store-calls")
    appendLine("stateReceiptOrderV1=batteryCompleted,batteryPublished,wifiCompleted,wifiPublished,mobileSignalCompleted,mobileSignalPublished")
    appendLine("${com.chaners.guiyuan.performance.StateReceiptEvidence.FIELD}=${evidence?.encode() ?: "unavailable"}")
    appendLine("stateReceiptNonPublicationIsNotWastedWork=true")
}

private fun StringBuilder.appendStatePathTiming(summary: com.chaners.guiyuan.performance.ActivitySummary) {
    val windowMs = summary.observedUntilElapsedMs - summary.observedFromElapsedMs
    val evidence = summary.statePathTiming?.takeIf { it.valid(summary.stateReceipts, windowMs) }
    appendLine("statePathTimingScope=selected-store-boundary-including-lock-wait")
    appendLine("statePathTimingOrderV1=batteryPublished,batteryNotPublished,wifiPublished,wifiNotPublished,mobilePublished,mobileNotPublished")
    appendLine("statePathTimingFieldsV1=samples,totalNs,maxNs,band0,band1,band2,band3,peakStartOffsetNs,peakJavaThreadId")
    appendLine("statePathPeakClock=relative-monotonic-nanoseconds-from-probe-activation-not-wall-time")
    appendLine("statePathPeakThreadId=java-thread-id-not-linux-tid")
    appendLine("${com.chaners.guiyuan.performance.StatePathTimingEvidence.FIELD}=${evidence?.encode(summary.stateReceipts, windowMs) ?: "unavailable"}")
    val labels = listOf("batteryPublished", "batteryNotPublished", "wifiPublished", "wifiNotPublished", "mobilePublished", "mobileNotPublished")
    evidence?.paths?.forEachIndexed { i, path ->
        appendPathTiming(labels[i], path.timing)
        appendLine("${labels[i]}PeakStartOffsetNs=${path.peakStartOffsetNs ?: "unavailable"}")
        appendLine("${labels[i]}PeakJavaThreadId=${path.peakJavaThreadId ?: "unavailable"}")
    }
}

private fun StringBuilder.appendSlowPaths(summary: com.chaners.guiyuan.performance.ActivitySummary) {
    val evidence = summary.slowPaths?.takeIf { it.valid(summary.observedUntilElapsedMs - summary.observedFromElapsedMs) }
    appendLine("[Selected slow module calls]")
    appendLine("slowPathSelection=longest-completed-calls-not-jank-classification")
    appendLine("slowPathThresholdNs=${com.chaners.guiyuan.performance.SlowPathEvidence.THRESHOLD_NS}")
    appendLine("slowPathEligibleCount=${evidence?.eligibleCount ?: "unavailable"}")
    appendLine("slowPathRetainedCount=${evidence?.events?.size ?: "unavailable"}")
    appendLine("slowPathNotRetainedCount=${evidence?.let { it.eligibleCount - it.events.size } ?: "unavailable"}")
    appendLine("slowPathBootTimeAnchorNs=${evidence?.bootTimeAnchorNs ?: "unavailable"}")
    appendLine("slowPathFields=path,startOffsetNs,durationNs,linuxTid,startBootTimeNs")
    evidence?.events?.forEach { event ->
        val absolute = evidence.bootTimeAnchorNs?.let { it + event.startOffsetNs }
        appendLine("slowPath=${event.path.name},${event.startOffsetNs},${event.durationNs},${event.linuxTid ?: "unavailable"},${absolute ?: "unavailable"}")
    }
}

private fun StringBuilder.appendLifecycleStages(stages: List<PerformanceLifecycleStage>?) {
    appendLine("[Recent module lifecycle]")
    appendLine("lifecycleScope=retained-returned-stages-of-observed-generation")
    appendLine("lifecycleMayPrecedeCapture=true")
    appendLine("lifecycleReturnedIsNotHookSuccess=true")
    appendLine("lifecycleNotWholeProcessStartup=true")
    appendLine("lifecycleElapsedIncludesWaitAndSynchronousCallbacks=true")
    appendLine("lifecycleSandboxBindRequestMayPostToMain=true")
    appendLine("lifecycleStageCount=${stages?.size ?: "unavailable"}")
    appendLine("lifecycleStageFields=stage,startedBootNs,durationNs,linuxTid")
    stages?.forEach { stage ->
        appendLine("lifecycleStage=${stage.stage},${stage.startedBootNs},${stage.durationNs},${stage.linuxTid}")
    }
}

private fun StringBuilder.appendOwnedWorkTiming(evidence: com.chaners.guiyuan.performance.OwnedWorkTiming?) {
    appendLine("[Selected owned work]")
    appendLine("ownedWorkScope=completed-config-reads-font-refresh-inventory-and-selected-render-boundaries")
    appendLine("ownedWorkIsNotAllBackgroundActivity=true")
    val valid = evidence?.takeIf { it.valid() }
    com.chaners.guiyuan.performance.OwnedWorkPath.entries.forEach { path ->
        appendPathTiming(path.reportPrefix, valid?.paths?.getOrNull(path.ordinal))
    }
}

private fun StringBuilder.appendOwnedActivity(evidence: com.chaners.guiyuan.performance.OwnedActivityEvidence?) {
    appendLine("[Selected listener and dispatch receipts]")
    appendLine("ownedActivityScope=four-preference-owners-and-existing-main-dispatch-sites")
    appendLine("ownedActivityNotLiveResourceCount=true")
    appendLine("dispatchAcceptedNotExecuted=true")
    val counts = evidence?.takeIf { it.valid() }?.counts
    com.chaners.guiyuan.performance.OwnedActivityEvent.entries.forEach { event ->
        appendLine("ownedActivity.${event.name}=${counts?.get(event.ordinal) ?: "unavailable"}")
    }
}

private fun StringBuilder.appendDispatchTiming(evidence: com.chaners.guiyuan.performance.DispatchTimingEvidence?) {
    appendLine("[Selected queued callback timing]")
    appendLine("dispatchTimingScope=feature-visual-font-existing-posted-callbacks")
    appendLine("dispatchQueueTiming=before-post-to-callback-entry")
    appendLine("dispatchExecutionTiming=callback-entry-to-normal-return-including-early-exit")
    appendLine("dispatchTimingNotNativeQueueOrExclusiveCpu=true")
    val paths = evidence?.takeIf { it.valid() }?.paths
    com.chaners.guiyuan.performance.DispatchPath.entries.forEach { path ->
        appendPathTiming(path.reportPrefix + "Queue", paths?.get(path.ordinal * 2))
        appendPathTiming(path.reportPrefix + "Execution", paths?.get(path.ordinal * 2 + 1))
    }
}

/** Trace command envelope is distinct from its actual producers' clock domains. */
private fun StringBuilder.appendTraceReceipt(receipt: PerfettoTraceReceipt?) {
    val verified = receipt?.takeIf { it.valid() }
    appendLine("[System trace]")
    appendLine("traceCaptureReceiptAvailable=${verified != null}")
    appendLine("traceContainsSystemEventsMayBeSensitive=true")
    appendLine("traceCompletenessAndFrameSourcesNotVerified=true")
    val inspected = verified?.inspection
    appendLine("traceInspectionCompleted=${inspected?.scanComplete ?: "unavailable"}")
    appendLine("traceLossReported=${inspected?.lossReported ?: "unavailable"}")
    appendLine("traceFtraceLossReported=${inspected?.ftraceLossReported ?: "unavailable"}")
    appendLine("traceBufferLossReported=${inspected?.bufferLossReported ?: "unavailable"}")
    appendLine("tracePacketLossReported=${inspected?.packetLossReported ?: "unavailable"}")
    appendLine("traceSeizedForBugreport=${inspected?.seizedForBugreport ?: "unavailable"}")
    appendLine("traceSlowFlushReported=${inspected?.slowFlushReported ?: "unavailable"}")
    appendLine("traceServiceDiscardedChunksObservedDelta=${inspected?.serviceDiscardedChunksDelta ?: "unavailable"}")
    appendLine("traceServiceDiscardedPatchesObservedDelta=${inspected?.serviceDiscardedPatchesDelta ?: "unavailable"}")
    appendLine("traceServiceInvalidPacketsObservedDelta=${inspected?.serviceInvalidPacketsDelta ?: "unavailable"}")
    appendLine("traceFtraceKernelOverrunObservedMaxDelta=${inspected?.kernelOverrunMaxDelta ?: "unavailable"}")
    appendLine("traceFtraceKernelCommitOverrunObservedMaxDelta=${inspected?.kernelCommitOverrunMaxDelta ?: "unavailable"}")
    appendLine("traceFtraceKernelDroppedEventsObservedMaxDelta=${inspected?.kernelDroppedEventsMaxDelta ?: "unavailable"}")
    appendLine("traceFailedFlushes=${inspected?.failedFlushes ?: "unavailable"}")
    appendLine("traceFinalFlushFailed=${inspected?.finalFlushFailed ?: "unavailable"}")
    appendLine("traceServiceStatsObserved=${inspected?.serviceStatsSeen ?: "unavailable"}")
    appendLine("traceFtraceBundles=${inspected?.ftraceBundles ?: "unavailable"}")
    appendLine("traceFrameTimelinePackets=${inspected?.frameTimelinePackets ?: "unavailable"}")
    appendLine("traceFtraceEventSpanMs=${inspected?.ftraceEventSpanMs ?: "unavailable"}")
    appendLine("traceFramePacketSpanMs=${inspected?.framePacketSpanMs ?: "unavailable"}")
    appendLine("traceAllSourcesStartedMarker=${inspected?.allSourcesStarted ?: "unavailable"}")
    appendLine("traceDisabledMarker=${inspected?.tracingDisabled ?: "unavailable"}")
    appendLine("traceCommandBootStartNs=${verified?.commandStartedBootNs ?: "unavailable"}")
    appendLine("traceCommandBootEndNs=${verified?.commandEndedBootNs ?: "unavailable"}")
    appendLine("traceStatus=${verified?.status?.name ?: if (receipt != null) "invalid-receipt" else "not-requested-or-not-started"}")
    appendLine("traceStopReason=${verified?.stopReason?.name ?: "unavailable"}")
    appendLine("traceSavedName=${verified?.savedName ?: "unavailable"}")
    appendLine("traceSavedBytes=${verified?.bytes ?: "unavailable"}")
    appendLine("traceSavedSha256=${verified?.sha256 ?: "unavailable"}")
    appendLine("traceCommandExitCode=${verified?.exitCode ?: "unavailable"}")
    appendLine("traceCommandOutputExcerpt=${verified?.stderrExcerpt ?: "unavailable"}")
    appendLine("traceCommandOutputTruncated=${verified?.stderrTruncated ?: "unavailable"}")
    appendLine("traceReadbackExitCode=${verified?.readback?.exitCode ?: "unavailable"}")
    appendLine("traceReadbackTimedOut=${verified?.readback?.timedOut ?: "unavailable"}")
    appendLine("traceReadbackErrorExcerpt=${verified?.readback?.stderrExcerpt ?: "unavailable"}")
    appendLine("traceReadbackErrorTruncated=${verified?.readback?.stderrTruncated ?: "unavailable"}")
    appendLine("traceSavedDirectory=${if (verified?.status == TraceCaptureStatus.SAVED) PerfettoTraceCapture.outputDirectory else "not-saved"}")
}
