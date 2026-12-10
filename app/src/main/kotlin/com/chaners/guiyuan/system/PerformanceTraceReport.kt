package com.chaners.guiyuan.system

/** Trace command envelope is distinct from its actual producers' clock domains. */
internal fun StringBuilder.appendTraceReceipt(receipt: PerfettoTraceReceipt?) {
    val verified = receipt?.takeIf { it.valid() }
    appendLine("[System trace]")
    appendLine("traceCaptureReceiptAvailable=${verified != null}")
    if (verified == null) {
        appendLine("traceStatus=${if (receipt != null) "invalid-receipt" else "not-requested-or-not-started"}")
        return
    }
    appendLine("traceContainsSystemEventsMayBeSensitive=true")
    appendLine("traceCompletenessAndFrameSourcesNotVerified=true")
    val inspected = verified.inspection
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
    appendLine("traceCommandBootStartNs=${verified.commandStartedBootNs ?: "unavailable"}")
    appendLine("traceCommandBootEndNs=${verified.commandEndedBootNs ?: "unavailable"}")
    appendLine("traceStatus=${verified.status.name}")
    appendLine("traceStopReason=${verified.stopReason?.name ?: "unavailable"}")
    appendLine("traceSavedName=${verified.savedName ?: "unavailable"}")
    appendLine("traceSavedBytes=${verified.bytes ?: "unavailable"}")
    appendLine("traceSavedSha256=${verified.sha256 ?: "unavailable"}")
    appendLine("traceCommandExitCode=${verified.exitCode ?: "unavailable"}")
    appendLine("traceCommandOutputExcerpt=${verified.stderrExcerpt ?: "unavailable"}")
    appendLine("traceCommandOutputTruncated=${verified.stderrTruncated ?: "unavailable"}")
    appendLine("traceReadbackExitCode=${verified.readback?.exitCode ?: "unavailable"}")
    appendLine("traceReadbackTimedOut=${verified.readback?.timedOut ?: "unavailable"}")
    appendLine("traceReadbackErrorExcerpt=${verified.readback?.stderrExcerpt ?: "unavailable"}")
    appendLine("traceReadbackErrorTruncated=${verified.readback?.stderrTruncated ?: "unavailable"}")
    appendLine("traceSavedDirectory=${if (verified.status == TraceCaptureStatus.SAVED) PerfettoTraceCapture.outputDirectory else "not-saved"}")
}
