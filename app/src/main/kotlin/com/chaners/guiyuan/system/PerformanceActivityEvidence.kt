package com.chaners.guiyuan.system

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.ActivitySummary
import com.chaners.guiyuan.performance.ModelLocationEvidence
import com.chaners.guiyuan.performance.parseActivityPathTiming
import com.chaners.guiyuan.performance.CcVisibilityEvidence
import com.chaners.guiyuan.performance.CcExpansionEvidence
import com.chaners.guiyuan.performance.RedrawOriginEvidence
import com.chaners.guiyuan.performance.StateReceiptEvidence
import com.chaners.guiyuan.performance.StatePathTimingEvidence
import com.chaners.guiyuan.performance.SlowPathEvidence
import com.chaners.guiyuan.performance.OwnedWorkTiming
import com.chaners.guiyuan.performance.OwnedActivityEvidence
import com.chaners.guiyuan.performance.DispatchTimingEvidence

/** Read-only evidence for one matching module activity session. */
@Serializable
internal data class ModuleActivitySample(
    val summary: ActivitySummary,
    val runtimeBuild: String,
    val runtimeSessionId: String,
    val lifecycleStages: List<PerformanceLifecycleStage>? = null,
)

@Serializable
internal enum class ModuleActivityFailure {
    SERVICE_UNAVAILABLE,
    LOG_CAPTURE_FAILED,
    LOG_OUTPUT_TRUNCATED,
    RESULT_NOT_OBSERVED,
}

@Serializable
internal sealed interface ModuleActivityOutcome {
    @Serializable
    @SerialName("measured")
    data class Measured(val value: ModuleActivitySample) : ModuleActivityOutcome
    @Serializable
    @SerialName("unavailable")
    data class Unavailable(val reason: ModuleActivityFailure) : ModuleActivityOutcome
}

/** Parse only current-session evidence; never reconstruct missing activity. */
internal fun interpretModuleActivityLog(
    snapshot: DiagLogReader.Snapshot,
    request: ActivityRequest,
    currentPid: Int,
): ModuleActivityOutcome {
    if (!snapshot.result.isSuccess) {
        return ModuleActivityOutcome.Unavailable(ModuleActivityFailure.LOG_CAPTURE_FAILED)
    }
    if (snapshot.result.truncated) {
        return ModuleActivityOutcome.Unavailable(ModuleActivityFailure.LOG_OUTPUT_TRUNCATED)
    }
    val summary = parseVerifiedModuleActivitySummary(snapshot, request, currentPid)
    return if (summary == null) {
        ModuleActivityOutcome.Unavailable(ModuleActivityFailure.RESULT_NOT_OBSERVED)
    } else {
        ModuleActivityOutcome.Measured(summary)
    }
}

internal fun parseVerifiedModuleActivitySummary(
    snapshot: DiagLogReader.Snapshot,
    request: ActivityRequest,
    currentPid: Int,
): ModuleActivitySample? {
    if (!snapshot.result.isSuccess || snapshot.result.truncated) return null
    val sample = parseModuleActivitySummary(snapshot.sessionLines, request, currentPid) ?: return null
    return sample.copy(lifecycleStages = lifecycleStages(snapshot.sessionLines, sample))
}

internal fun parseModuleActivitySummary(
    lines: List<String>,
    request: ActivityRequest,
    currentPid: Int,
): ModuleActivitySample? {
    if (currentPid <= 0) return null
    return lines.asReversed().asSequence()
        .mapNotNull(DiagProtocol::parse)
        .filter { it.component == "performance" && it.event == "performance.activitySummary" }
        .firstNotNullOfOrNull { event -> parseMatchingActivity(event, request, currentPid) }
}

private fun parseMatchingActivity(
    event: DiagEvent,
    request: ActivityRequest,
    currentPid: Int,
): ModuleActivitySample? {
    if (event.schemaVersion < DiagProtocol.SchemaVersion) return null
    if (event.state != "complete" || event.fields["requestToken"] != request.token) return null
    val build = event.fields["build"]?.takeIf { it.isNotBlank() } ?: return null
    val session = event.fields["sessionId"] ?: return null
    if (!session.startsWith("$build-$currentPid-")) return null
    val start = event.fields["observedFromElapsedMs"]?.toLongOrNull() ?: return null
    val end = event.fields["observedUntilElapsedMs"]?.toLongOrNull() ?: return null
    if (!request.acceptsObservation(start, end)) return null
    val names = listOf("modelEvaluations", "modelChanges", "redrawRequests", "completedDraws")
    val values = names.map { event.fields[it]?.toLongOrNull()?.takeIf { n -> n >= 0L } ?: return null }
    val cc = parseCcVisibility(event.fields)
    val receipts = StateReceiptEvidence.decode(event.fields[StateReceiptEvidence.FIELD])
    return ModuleActivitySample(
        summary = ActivitySummary(
            request.token, start, end, values[0], values[1], values[2], values[3], cc,
            modelTiming = parseActivityPathTiming(event.fields, "model", values[0]),
            drawTiming = parseActivityPathTiming(event.fields, "draw", values[3]),
            redrawEvidence = parseRedrawOrigins(event.fields, values[2]),
            modelLocations = ModelLocationEvidence.decode(event.fields[ModelLocationEvidence.FIELD], values[1]),
            ccExpansionEvidence = parseCcExpansion(event.fields, cc),
            stateReceipts = receipts,
            statePathTiming = StatePathTimingEvidence.decode(event.fields[StatePathTimingEvidence.FIELD], receipts, end - start),
            slowPaths = SlowPathEvidence.decode(event.fields[SlowPathEvidence.FIELD], end - start, start),
            ownedWorkTiming = OwnedWorkTiming.decode(event.fields[OwnedWorkTiming.FIELD_V2], current = true)
                ?: OwnedWorkTiming.decode(event.fields[OwnedWorkTiming.FIELD]),
            ownedActivity = OwnedActivityEvidence.decode(event.fields[OwnedActivityEvidence.FIELD]),
            dispatchTiming = DispatchTimingEvidence.decode(event.fields[DispatchTimingEvidence.FIELD]),
        ),
        runtimeBuild = build,
        runtimeSessionId = session,
    )
}

private fun parseCcVisibility(fields: Map<String, String>): CcVisibilityEvidence? {
    val receipts = fields["ccVisibilityReceipts"]?.toLongOrNull() ?: return null
    val pairs = fields["ccVisibleHiddenPairs"]?.toLongOrNull() ?: return null
    if (receipts <= 0L || pairs !in 0L..(receipts / 2L)) return null
    return CcVisibilityEvidence(receipts, pairs)
}

/** Optional v5 fields: old B2047 diagnostic summaries remain valid without them. */
private fun parseRedrawOrigins(fields: Map<String, String>, total: Long): RedrawOriginEvidence? {
    val names = listOf(
        "redrawSourceModel", "redrawSourceTint", "redrawSourceVisual",
        "redrawSourceViewport", "redrawSourceOther", "redrawDirectTransition",
        "redrawVisibilityRevealed", "redrawVisibilityRedundant",
    )
    val values = names.map { fields[it]?.toLongOrNull()?.takeIf { n -> n >= 0L } ?: return null }
    var remaining = total
    for (value in values.take(5)) {
        if (value > remaining) return null
        remaining -= value
    }
    if (remaining != 0L) return null
    return RedrawOriginEvidence(
        model = values[0], tint = values[1], visual = values[2], viewport = values[3],
        other = values[4], nativeTransition = values[5],
        visibilityRevealed = values[6], redundantVisible = values[7],
    )
}

private fun parseCcExpansion(
    fields: Map<String, String>,
    visibility: CcVisibilityEvidence?,
): CcExpansionEvidence? {
    val samples = fields["ccNativeFractionReceipts"]?.toLongOrNull() ?: return null
    val fullPairs = fields["ccFullRangeVisibleHiddenPairs"]?.toLongOrNull() ?: return null
    if (samples <= 0L || fullPairs < 0L || fullPairs > (visibility?.visibleHiddenPairs ?: 0L)) return null
    return CcExpansionEvidence(samples, fullPairs)
}
