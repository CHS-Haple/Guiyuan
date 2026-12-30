package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityPathTiming
import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.DispatchPath
import com.chaners.guiyuan.performance.DispatchTimingEvidence
import com.chaners.guiyuan.performance.OwnedActivityEvent
import com.chaners.guiyuan.performance.OwnedActivityEvidence
import com.chaners.guiyuan.performance.OwnedWorkPath
import com.chaners.guiyuan.performance.OwnedWorkTiming
import com.chaners.guiyuan.performance.SlowPathEvidence
import com.chaners.guiyuan.performance.StatePathTimingEvidence
import com.chaners.guiyuan.performance.StateReceiptEvidence

internal fun StringBuilder.appendPathTiming(prefix: String, timing: ActivityPathTiming?) {
    appendLine("${prefix}TimingSamples=${timing?.samples ?: "unavailable"}")
    appendLine("${prefix}TimingTotalNs=${timing?.totalNs ?: "unavailable"}")
    appendLine("${prefix}TimingMeanNs=${timing?.meanNs?.toReportDecimal() ?: "unavailable"}")
    appendLine("${prefix}TimingMaxNs=${timing?.maxNs ?: "unavailable"}")
    appendLine("${prefix}TimingBandsV1=${timing?.verifiedBands()?.joinToString(",") ?: "unavailable"}")
}

internal fun StringBuilder.appendStateReceipts(evidence: StateReceiptEvidence?) {
    appendLine("stateReceiptScope=selected-completed-collector-store-calls")
    appendLine("stateReceiptOrderV1=batteryCompleted,batteryPublished,wifiCompleted,wifiPublished,mobileSignalCompleted,mobileSignalPublished")
    appendLine("${StateReceiptEvidence.FIELD}=${evidence?.encode() ?: "unavailable"}")
    appendLine("stateReceiptNonPublicationIsNotWastedWork=true")
}

internal fun StringBuilder.appendStatePathTiming(summary: ActivitySummary) {
    val windowMs = summary.observedUntilElapsedMs - summary.observedFromElapsedMs
    val evidence = summary.statePathTiming?.takeIf { it.valid(summary.stateReceipts, windowMs) }
    appendLine("statePathTimingScope=selected-store-boundary-including-lock-wait")
    val labels = listOf("batteryPublished", "batteryNotPublished", "wifiPublished", "wifiNotPublished", "mobilePublished", "mobileNotPublished")
    appendLine("statePathTimingOrderV1=${labels.joinToString(",")}")
    appendLine("statePathTimingFieldsV1=samples,totalNs,maxNs,band0,band1,band2,band3,peakStartOffsetNs,peakJavaThreadId")
    appendLine("statePathPeakClock=relative-monotonic-nanoseconds-from-probe-activation-not-wall-time")
    appendLine("statePathPeakThreadId=java-thread-id-not-linux-tid")
    appendLine("${StatePathTimingEvidence.FIELD}=${evidence?.encode(summary.stateReceipts, windowMs) ?: "unavailable"}")
    evidence?.paths?.forEachIndexed { i, path ->
        appendPathTiming(labels[i], path.timing)
        appendLine("${labels[i]}PeakStartOffsetNs=${path.peakStartOffsetNs ?: "unavailable"}")
        appendLine("${labels[i]}PeakJavaThreadId=${path.peakJavaThreadId ?: "unavailable"}")
    }
}

internal fun StringBuilder.appendSlowPaths(summary: ActivitySummary) {
    val evidence = summary.slowPaths?.takeIf { it.valid(summary.observedUntilElapsedMs - summary.observedFromElapsedMs) }
    appendLine("[Selected slow module calls]")
    appendLine("slowPathSelection=longest-completed-calls-not-jank-classification")
    appendLine("slowPathThresholdNs=${SlowPathEvidence.THRESHOLD_NS}")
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

internal fun StringBuilder.appendOwnedWorkTiming(evidence: OwnedWorkTiming?) {
    appendLine("[Selected owned work]")
    val valid = evidence?.takeIf { it.valid() }
    if (valid == null) {
        appendLine("ownedWorkTiming=unavailable")
        return
    }
    appendLine("ownedWorkScope=completed-config-reads-font-refresh-inventory-and-selected-render-boundaries")
    appendLine("ownedWorkIsNotAllBackgroundActivity=true")
    OwnedWorkPath.entries.forEach { path ->
        appendPathTiming(path.reportPrefix, valid.paths.getOrNull(path.ordinal))
    }
}

internal fun StringBuilder.appendOwnedActivity(evidence: OwnedActivityEvidence?) {
    appendLine("[Selected listener and dispatch receipts]")
    val counts = evidence?.takeIf { it.valid() }?.counts
    if (counts == null) {
        appendLine("ownedActivity=unavailable")
        return
    }
    appendLine("ownedActivityScope=four-preference-owners-and-existing-main-dispatch-sites")
    appendLine("ownedActivityNotLiveResourceCount=true")
    appendLine("dispatchAcceptedNotExecuted=true")
    OwnedActivityEvent.entries.forEach { event ->
        appendLine("ownedActivity.${event.name}=${counts[event.ordinal]}")
    }
}

internal fun StringBuilder.appendDispatchTiming(evidence: DispatchTimingEvidence?) {
    appendLine("[Selected queued callback timing]")
    val paths = evidence?.takeIf { it.valid() }?.paths
    if (paths == null) {
        appendLine("dispatchTiming=unavailable")
        return
    }
    appendLine("dispatchTimingScope=feature-visual-font-existing-posted-callbacks")
    appendLine("dispatchQueueTiming=before-post-to-callback-entry")
    appendLine("dispatchExecutionTiming=callback-entry-to-normal-return-including-early-exit")
    appendLine("dispatchTimingNotNativeQueueOrExclusiveCpu=true")
    DispatchPath.entries.forEach { path ->
        appendPathTiming(path.reportPrefix + "Queue", paths[path.ordinal * 2])
        appendPathTiming(path.reportPrefix + "Execution", paths[path.ordinal * 2 + 1])
    }
}
