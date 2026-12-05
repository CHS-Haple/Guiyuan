package com.chaners.guiyuan.system

import android.content.Context
import kotlinx.coroutines.CancellationException

/** Bounded sample acquisition; timing and observation boundaries remain session-owned. */
internal class PerformanceRoundSampler(
    private val measure: suspend (PerformanceDuration, () -> Unit) -> CpuOutcome,
    private val runtime: PerformanceRuntimeAccess?,
) {
    suspend fun sample(
        duration: PerformanceDuration,
        onWindowStarted: () -> Unit,
        closeObservation: () -> Boolean,
    ): PerformanceRound? {
        val client = runtime?.activityClient
        val context = runtime?.context
        if (client == null || context == null) {
            val outcome = measureSafely(duration, onWindowStarted)
            return if (closeObservation()) PerformanceRound(outcome) else null
        }
        return client.withRequest(duration) { request ->
            val outcome = measureSafely(duration, onWindowStarted)
            if (request != null && outcome is CpuOutcome.Measured) client.awaitObservationEnd(request)
            if (closeObservation()) {
                val activity = when {
                    request == null -> ModuleActivityOutcome.Unavailable(ModuleActivityFailure.SERVICE_UNAVAILABLE)
                    outcome !is CpuOutcome.Measured -> ModuleActivityOutcome.Unavailable(ModuleActivityFailure.RESULT_NOT_OBSERVED)
                    else -> readActivitySafely(client, context, request, outcome.value.pid)
                }
                PerformanceRound(outcome, activity)
            } else null
        }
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
