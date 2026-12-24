package com.chaners.guiyuan.system

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal enum class TraceExecutionPhase { WAITING, STARTING, STARTED, UNAVAILABLE, FINALIZING }

/** Both workload types use the same CPU measurement source. */
internal fun interface PerformanceCpuMeasurement {
    suspend fun fixed(duration: PerformanceDuration, onWindowStarted: () -> Unit): CpuOutcome

    suspend fun manual(onWindowStarted: () -> Unit, awaitEnd: suspend () -> Unit): CpuOutcome {
        onWindowStarted()
        awaitEnd()
        return CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
    }
}

/** Bounded sample acquisition; timing and observation boundaries remain session-owned. */
internal class PerformanceRoundSampler(
    private val measure: PerformanceCpuMeasurement,
    private val runtime: PerformanceRuntimeAccess?,
    private val onTracePhase: (TraceExecutionPhase) -> Unit = {},
) {
    suspend fun sample(
        duration: PerformanceDuration,
        onWindowStarted: () -> Unit,
        exploratory: Boolean = false,
        trace: Boolean = false,
        closeObservation: () -> Boolean,
    ): PerformanceRound? = withSystemTrace(trace, duration) { finishTrace ->
        sampleFixed(duration, onWindowStarted, exploratory) {
            closeObservation().also { if (it) finishTrace() }
        }
    }

    private suspend fun sampleFixed(
        duration: PerformanceDuration,
        onWindowStarted: () -> Unit,
        exploratory: Boolean,
        closeObservation: () -> Boolean,
    ): PerformanceRound? {
        val client = runtime?.activityClient
        val context = runtime?.context
        if (client == null || context == null) {
            val outcome = measureSafely(duration, onWindowStarted)
            return if (closeObservation()) PerformanceRound(outcome) else null
        }
        return client.withRequest(duration) { request ->
            // In the exploratory case the module request, not successful CPU
            // endpoint acquisition, is the primary observation. It still expires
            // in SystemUI even when this app is temporarily cached/frozen.
            val independent = exploratory && request != null
            if (independent) onWindowStarted()
            val outcome = measureSafely(duration, if (independent) ({}) else onWindowStarted)
            if (request != null && (outcome is CpuOutcome.Measured || independent)) client.awaitObservationEnd(request)
            val shouldRetain = closeObservation()
            if (shouldRetain) {
                val pid = activityPid(context, outcome, independent)
                val activity = when {
                    request == null -> ModuleActivityOutcome.Unavailable(ModuleActivityFailure.SERVICE_UNAVAILABLE)
                    pid == null -> ModuleActivityOutcome.Unavailable(ModuleActivityFailure.RESULT_NOT_OBSERVED)
                    else -> readActivitySafely(client, context, request, pid)
                }
                PerformanceRound(outcome, activity)
            } else null
        }
    }

    /** User completion and a failed lease both release the CPU endpoint wait. */
    suspend fun sampleManual(
        stop: Deferred<Unit>,
        onWindowStarted: () -> Unit,
        trace: Boolean = false,
        closeObservation: () -> Boolean,
    ): PerformanceRound? = withSystemTrace(trace, null) { finishTrace ->
        sampleManualWindow(stop, onWindowStarted) {
            closeObservation().also { if (it) finishTrace() }
        }
    }

    private suspend fun sampleManualWindow(
        stop: Deferred<Unit>,
        onWindowStarted: () -> Unit,
        closeObservation: () -> Boolean,
    ): PerformanceRound? {
        val client = runtime?.activityClient
        val context = runtime?.context
        if (client == null || context == null) {
            val outcome = measureManualSafely(onWindowStarted) { stop.await() }
            return if (closeObservation()) PerformanceRound(outcome) else null
        }
        return client.withManualRequest(stop) { lease ->
            val outcome = measureManualSafely(onWindowStarted) {
                select<Unit> {
                    stop.onAwait { }
                    lease.onAwait { }
                }
            }
            val final = lease.await()
            if (!closeObservation()) null else {
                val pid = activityPid(context, outcome, independent = true)
                val activity = when {
                    final == null -> ModuleActivityOutcome.Unavailable(ModuleActivityFailure.SERVICE_UNAVAILABLE)
                    pid == null -> ModuleActivityOutcome.Unavailable(ModuleActivityFailure.RESULT_NOT_OBSERVED)
                    else -> readActivitySafely(client, context, final, pid)
                }
                PerformanceRound(
                    outcome, activity,
                    issue = if (final == null) PerformanceInterruption.MODULE_CONNECTION_LOST else null,
                )
            }
        }
    }

    /** Trace failure is evidence, not a reason to end the base test. Start before publishing the module request. */
    private suspend fun withSystemTrace(
        enabled: Boolean,
        duration: PerformanceDuration?,
        sample: suspend (() -> Unit) -> PerformanceRound?,
    ): PerformanceRound? {
        val context = runtime?.context
        if (!enabled) return sample {}
        if (context == null) {
            onTracePhase(TraceExecutionPhase.UNAVAILABLE)
            return sample {}
        }
        onTracePhase(TraceExecutionPhase.STARTING)
        return coroutineScope {
            val stop = CompletableDeferred<Unit>()
            val ready = CompletableDeferred<Boolean>()
            var staged: StagedPerfettoTrace? = null
            val capture = async {
                PerfettoNativeCapture.capture(context, stop, ready, duration) { staged = it }
            }
            try {
                val started = ready.await()
                onTracePhase(if (started) TraceExecutionPhase.STARTED else TraceExecutionPhase.UNAVAILABLE)
                val round = sample {
                    if (started) onTracePhase(TraceExecutionPhase.FINALIZING)
                    stop.complete(Unit)
                }
                if (round == null) null else {
                    stop.complete(Unit)
                    round.copy(trace = capture.await().publish())
                }
            } finally {
                withContext(NonCancellable) {
                    capture.cancelAndJoin()
                    withContext(Dispatchers.IO) { staged?.discard() }
                }
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun measureManualSafely(onWindowStarted: () -> Unit, awaitEnd: suspend () -> Unit): CpuOutcome {
        var started = false
        return try {
            measure.manual({ started = true; onWindowStarted() }, awaitEnd)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (!started) onWindowStarted()
            awaitEnd()
            CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        }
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
            measure.fixed(duration, onWindowStarted)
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
