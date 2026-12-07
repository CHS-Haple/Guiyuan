package com.chaners.guiyuan.system

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

import android.content.Context
import android.os.SystemClock
import com.chaners.guiyuan.performance.ACTIVITY_FINISH_GRACE_MS
import com.chaners.guiyuan.performance.MANUAL_ACTIVITY_RENEW_MS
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
import com.chaners.guiyuan.performance.PERFORMANCE_REQUEST_KEY
import com.chaners.guiyuan.settings.RUNTIME_REMOTE_PREFS_NAME
import io.github.libxposed.service.XposedService
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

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

/** No permanently running work: one request, one bounded wait, one log snapshot. */
internal class PerformanceActivityClient(
    private val service: () -> XposedService?,
) {
    suspend fun <T> withRequest(
        duration: PerformanceDuration,
        sample: suspend (ActivityRequest?) -> T,
    ): T {
        val now = SystemClock.elapsedRealtime()
        val request = ActivityRequest(
            token = UUID.randomUUID().toString(),
            createdElapsedMs = now,
            expiresElapsedMs = now + duration.seconds * 1_000L + 2_000L,
        )
        if (!request.isValid(now)) return sample(null)
        return withOwnedActivityRequest(request, ::publish, ::clear, sample)
    }

    /** The same token survives renewals; a cancelled session removes only its own request. */
    suspend fun <T> withManualRequest(
        stop: Deferred<Unit>,
        sample: suspend (Deferred<ActivityRequest?>) -> T,
    ): T? {
        val request = ActivityRequest.startManual(UUID.randomUUID().toString(), SystemClock.elapsedRealtime())
            ?: return null
        try {
            if (!publish(request)) return null
            return coroutineScope {
                val completion = async {
                    val final = maintainManualActivityRequest(
                        request,
                        awaitStop = { withTimeoutOrNull(MANUAL_ACTIVITY_RENEW_MS) { stop.await(); true } == true },
                        now = SystemClock::elapsedRealtime,
                        write = ::replaceManual,
                    )
                    if (final != null) {
                        val remaining = requireNotNull(final.finishElapsedMs) + ACTIVITY_FINISH_GRACE_MS - SystemClock.elapsedRealtime()
                        if (remaining > 0L) delay(remaining)
                    }
                    final
                }
                try {
                    sample(completion)
                } finally {
                    completion.cancelAndJoin()
                }
            }
        } finally {
            withContext(NonCancellable) { clearManual(request) }
        }
    }

    private suspend fun replaceManual(previous: ActivityRequest, next: ActivityRequest): Boolean =
        withContext(Dispatchers.IO) { replaceManualOnIo(previous, next) }

    private fun replaceManualOnIo(previous: ActivityRequest, next: ActivityRequest): Boolean {
        val remote = remotePreferences() ?: return false
        return runCatching {
            if (remote.getString(PERFORMANCE_REQUEST_KEY, null) != previous.encode() ||
                !next.isValid(SystemClock.elapsedRealtime())) false
            else remote.edit()?.putString(PERFORMANCE_REQUEST_KEY, next.encode())?.commit() == true
        }.onFailure(::rethrowPerformanceCancellationOrFatal).getOrDefault(false)
    }

    private suspend fun clearManual(initial: ActivityRequest) = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout<Unit>(2_000L) {
                clearManualOnIo(initial)
            }
        }.onFailure(::rethrowPerformanceFatal)
        Unit
    }

    private fun clearManualOnIo(initial: ActivityRequest) {
        val remote = remotePreferences() ?: return
        // Renewal may commit before a cancelled Binder result returns to the caller.
        val prefix = "2|${initial.token}|${initial.createdElapsedMs}|"
        if (remote.getString(PERFORMANCE_REQUEST_KEY, null)?.startsWith(prefix) == true) {
            remote.edit()?.remove(PERFORMANCE_REQUEST_KEY)?.commit()
        }
    }

    suspend fun canRequest(): Boolean = withContext(Dispatchers.IO) { remotePreferences() != null }

    private suspend fun publish(request: ActivityRequest): Boolean = withContext(Dispatchers.IO) {
        publishOnIo(request)
    }

    private fun publishOnIo(request: ActivityRequest): Boolean {
        val remote = remotePreferences() ?: return false
        if (!request.isValid(SystemClock.elapsedRealtime())) return false
        return runCatching {
            remote.edit()?.putString(PERFORMANCE_REQUEST_KEY, request.encode())?.commit() == true
        }.onFailure(::rethrowPerformanceCancellationOrFatal).getOrDefault(false)
    }

    /** Keep observing interference until every admissible module completion has ended. */
    suspend fun awaitObservationEnd(request: ActivityRequest) {
        val remaining = request.expiresElapsedMs + ACTIVITY_FINISH_GRACE_MS - SystemClock.elapsedRealtime()
        if (remaining > 0L) delay(remaining)
    }

    suspend fun read(
        context: Context,
        request: ActivityRequest,
        currentPid: Int,
    ): ModuleActivityOutcome {
        val log = PerformanceLogReader.read(context, request, currentPid)
        return interpretModuleActivityLog(log, request, currentPid)
    }

    private suspend fun clear(request: ActivityRequest) {
        // An interrupted app must not keep the module's observer alive; absolute
        // expiry on the module side is the final safety bound if Binder is unavailable.
        withContext(Dispatchers.IO) {
            runCatching {
                withTimeout(2_000L) { clearOnIo(request) }
            }.onFailure(::rethrowPerformanceFatal)
        }
    }

    private fun clearOnIo(request: ActivityRequest) {
        val remote = remotePreferences() ?: return
        if (remote.getString(PERFORMANCE_REQUEST_KEY, null) == request.encode()) {
            remote.edit()?.remove(PERFORMANCE_REQUEST_KEY)?.commit()
        }
    }

    private fun remotePreferences() = runCatching {
        service()?.takeIf { it.apiVersion >= 102 && "com.android.systemui" in it.scope }
            ?.getRemotePreferences(RUNTIME_REMOTE_PREFS_NAME)
    }.onFailure(::rethrowPerformanceCancellationOrFatal).getOrNull()
}

/** One writer orders renewals and finalization. A failed renewal must not start a new observation. */
internal suspend fun maintainManualActivityRequest(
    initial: ActivityRequest,
    awaitStop: suspend () -> Boolean,
    now: () -> Long,
    write: suspend (ActivityRequest, ActivityRequest) -> Boolean,
): ActivityRequest? {
    var current = initial
    while (true) {
        val stop = awaitStop()
        val time = now()
        val next = (if (stop) current.requestFinish(time) else current.renew(time)) ?: return null
        if (!write(current, next)) return null
        if (stop) return next
        current = next
    }
}

/** Own the token before publication: cancellation of the dispatch back from IO must not leak it. */
internal suspend fun <T> withOwnedActivityRequest(
    request: ActivityRequest,
    publish: suspend (ActivityRequest) -> Boolean,
    clear: suspend (ActivityRequest) -> Unit,
    sample: suspend (ActivityRequest?) -> T,
): T {
    try {
        val published = publish(request)
        currentCoroutineContext().ensureActive()
        if (published) return sample(request)
    } finally {
        withContext(NonCancellable) { clear(request) }
    }
    currentCoroutineContext().ensureActive()
    return sample(null)
}

private fun rethrowPerformanceCancellationOrFatal(error: Throwable) {
    if (error is CancellationException) throw error
    rethrowPerformanceFatal(error)
}

private fun rethrowPerformanceFatal(error: Throwable) {
    if (error is VirtualMachineError || error is ThreadDeath) throw error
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
