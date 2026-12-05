package com.chaners.guiyuan.system

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Bounded sample acquisition; timing and observation boundaries remain session-owned. */
internal class PerformanceRoundSampler(
    private val measure: suspend (PerformanceDuration, () -> Unit) -> CpuOutcome,
    private val runtime: PerformanceRuntimeAccess?,
) {
    suspend fun sample(
        duration: PerformanceDuration,
        onWindowStarted: () -> Unit,
        exploratory: Boolean = false,
        trace: Boolean = false,
        closeObservation: () -> Boolean,
    ): PerformanceRound? {
        val client = runtime?.activityClient
        val context = runtime?.context
        if (client == null || context == null) {
            val outcome = measureSafely(duration, onWindowStarted)
            return if (closeObservation()) PerformanceRound(outcome) else null
        }
        return client.withRequest(duration) { request -> coroutineScope {
            var stagedTrace: StagedPerfettoTrace? = null
            val traceCapture = if (trace && request != null) async {
                PerfettoTraceCapture.capture(context).also { stagedTrace = it }
            } else null
            try {
            // In the exploratory case the module request, not successful CPU
            // endpoint acquisition, is the primary observation. It still expires
            // in SystemUI even when this app is temporarily cached/frozen.
            val independent = exploratory && request != null
            if (independent) onWindowStarted()
            val outcome = measureSafely(duration, if (independent) ({}) else onWindowStarted)
            if (request != null && (outcome is CpuOutcome.Measured || independent)) client.awaitObservationEnd(request)
            val shouldRetain = closeObservation()
            if (!shouldRetain) traceCapture?.cancel()
            if (shouldRetain) {
                val pid = activityPid(context, outcome, independent)
                val activity = when {
                    request == null -> ModuleActivityOutcome.Unavailable(ModuleActivityFailure.SERVICE_UNAVAILABLE)
                    pid == null -> ModuleActivityOutcome.Unavailable(ModuleActivityFailure.RESULT_NOT_OBSERVED)
                    else -> readActivitySafely(client, context, request, pid)
                }
                // Publish only after the round has been accepted. Otherwise a
                // cancelled sample could leave an orphan in shared Downloads.
                PerformanceRound(outcome, activity, trace = traceCapture?.await()?.publish())
            } else null
            } finally {
                if (traceCapture != null) {
                    withContext(NonCancellable) {
                        traceCapture.cancelAndJoin()
                        withContext(Dispatchers.IO) { stagedTrace?.discard() }
                    }
                }
            }
        } }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun activityPid(context: Context, outcome: CpuOutcome, independent: Boolean): Int? {
        if (!independent) return (outcome as? CpuOutcome.Measured)?.value?.pid
        if (outcome is CpuOutcome.Unavailable && outcome.reason == CpuFailure.PROCESS_RESTARTED) return null
        val live = try {
            SystemUiCpuSampler.currentIdentity(context)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        return exploratoryActivityPid(outcome, live)
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun readActivitySafely(
        client: PerformanceActivityClient,
        context: Context,
        request: com.chaners.guiyuan.performance.ActivityRequest,
        pid: Int,
    ): ModuleActivityOutcome = try {
        client.read(context, request, pid)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        ModuleActivityOutcome.Unavailable(ModuleActivityFailure.RESULT_NOT_OBSERVED)
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun measureSafely(duration: PerformanceDuration, onWindowStarted: () -> Unit): CpuOutcome =
        try {
            measure(duration, onWindowStarted)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        }
}

/** Fresh process identity can admit token-scoped evidence, not reconstruct CPU counters. */
internal fun exploratoryActivityPid(outcome: CpuOutcome, live: CpuSnapshot?): Int? {
    if (live == null || live.pid <= 0 || live.startTicks <= 0L) return null
    if (outcome is CpuOutcome.Unavailable && outcome.reason == CpuFailure.PROCESS_RESTARTED) return null
    val measured = (outcome as? CpuOutcome.Measured)?.value
    if (measured != null && (live.pid != measured.pid || live.startTicks != measured.startTicks)) return null
    return live.pid
}
