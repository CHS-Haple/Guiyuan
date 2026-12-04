package com.chaners.guiyuan.system

import android.content.Context
import androidx.annotation.MainThread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface PerformanceState {
    val duration: PerformanceDuration

    data class Idle(override val duration: PerformanceDuration) : PerformanceState
    data class Running(override val duration: PerformanceDuration) : PerformanceState
    data class Cancelling(override val duration: PerformanceDuration) : PerformanceState
    data class Cancelled(override val duration: PerformanceDuration) : PerformanceState
    data class Finished(
        override val duration: PerformanceDuration,
        val outcome: CpuOutcome,
    ) : PerformanceState
}

/** App-process owner. All control/state writes are serialized on the main dispatcher. */
internal class PerformanceSession(
    private val measure: suspend (PerformanceDuration) -> CpuOutcome,
    private val scope: CoroutineScope,
) {
    constructor(context: Context) : this(
        measure = { SystemUiCpuSampler.measure(context.applicationContext, it) },
        scope = CoroutineScope(Dispatchers.Main.immediate),
    )

    private val mutableState = MutableStateFlow<PerformanceState>(PerformanceState.Idle(PerformanceDuration.STANDARD))
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    @MainThread
    fun select(duration: PerformanceDuration) {
        if (job != null || duration == mutableState.value.duration) return
        mutableState.value = PerformanceState.Idle(duration)
    }

    @MainThread
    fun start() {
        if (job != null) return
        val duration = mutableState.value.duration
        mutableState.value = PerformanceState.Running(duration)
        val next = scope.launch(start = CoroutineStart.LAZY) {
            val outcome = measureSafely(duration)
            if (mutableState.value is PerformanceState.Running) {
                mutableState.value = PerformanceState.Finished(duration, outcome)
            }
        }
        job = next
        // Also runs when a lazy coroutine is cancelled before its body starts.
        // Keep admission closed until the preceding RootShell cleanup completes.
        next.invokeOnCompletion {
            scope.launch { finish(next, duration) }
        }
        next.start()
    }

    @MainThread
    fun cancel() {
        val active = job ?: return
        if (mutableState.value !is PerformanceState.Running) return
        mutableState.value = PerformanceState.Cancelling(mutableState.value.duration)
        active.cancel()
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun measureSafely(duration: PerformanceDuration): CpuOutcome =
        try {
            measure(duration)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        }

    @MainThread
    private fun finish(completed: Job, duration: PerformanceDuration) {
        if (job !== completed) return
        job = null
        if (mutableState.value is PerformanceState.Running || mutableState.value is PerformanceState.Cancelling) {
            mutableState.value = PerformanceState.Cancelled(duration)
        }
    }
}
