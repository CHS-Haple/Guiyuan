package com.chaners.guiyuan.system

import android.content.Context
import androidx.annotation.MainThread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class PerformanceScenario(val duration: PerformanceDuration) {
    IDLE_HOME(PerformanceDuration.EXTENDED),
    CONTROL_CENTER(PerformanceDuration.STANDARD),
    ;

    companion object {
        const val PREPARATION_SECONDS = 10
    }
}

internal sealed interface PerformanceState {
    val scenario: PerformanceScenario
    val duration: PerformanceDuration get() = scenario.duration

    data class Idle(override val scenario: PerformanceScenario) : PerformanceState
    data class Preparing(override val scenario: PerformanceScenario) : PerformanceState
    data class Running(override val scenario: PerformanceScenario) : PerformanceState
    data class Cancelling(override val scenario: PerformanceScenario) : PerformanceState
    data class Cancelled(override val scenario: PerformanceScenario) : PerformanceState
    data class Finished(
        override val scenario: PerformanceScenario,
        val outcome: CpuOutcome,
        val activity: ModuleActivityOutcome = ModuleActivityOutcome.Unavailable(ModuleActivityFailure.SERVICE_UNAVAILABLE),
    ) : PerformanceState
}

/** App-process owner. All control/state writes are serialized on the main dispatcher. */
internal class PerformanceSession(
    private val measure: suspend (PerformanceDuration) -> CpuOutcome,
    private val scope: CoroutineScope,
    private val activityClient: PerformanceActivityClient? = null,
    private val applicationContext: Context? = null,
    private val prepare: suspend () -> Unit = { delay(PerformanceScenario.PREPARATION_SECONDS * 1_000L) },
) {
    constructor(context: Context, activityClient: PerformanceActivityClient) : this(
        measure = { SystemUiCpuSampler.measure(context.applicationContext, it) },
        scope = CoroutineScope(Dispatchers.Main.immediate),
        activityClient = activityClient,
        applicationContext = context.applicationContext,
    )

    private val mutableState = MutableStateFlow<PerformanceState>(PerformanceState.Idle(PerformanceScenario.IDLE_HOME))
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    @MainThread
    fun select(scenario: PerformanceScenario) {
        if (job != null || scenario == mutableState.value.scenario) return
        mutableState.value = PerformanceState.Idle(scenario)
    }

    @MainThread
    fun start() {
        if (job != null) return
        val scenario = mutableState.value.scenario
        mutableState.value = PerformanceState.Preparing(scenario)
        val next = scope.launch(start = CoroutineStart.LAZY) {
            prepare()
            mutableState.value = PerformanceState.Running(scenario)
            val finished = sampleSafely(scenario)
            if (mutableState.value is PerformanceState.Running) {
                mutableState.value = finished
            }
        }
        job = next
        // Also runs when a lazy coroutine is cancelled before its body starts.
        // Keep admission closed until the preceding RootShell cleanup completes.
        next.invokeOnCompletion {
            scope.launch { finish(next, scenario) }
        }
        next.start()
    }

    @MainThread
    fun cancel() {
        val active = job ?: return
        val current = mutableState.value
        if (current !is PerformanceState.Running && current !is PerformanceState.Preparing) return
        mutableState.value = PerformanceState.Cancelling(current.scenario)
        active.cancel()
    }

    private suspend fun sampleSafely(scenario: PerformanceScenario): PerformanceState.Finished {
        val duration = scenario.duration
        val client = activityClient
        val context = applicationContext
        val request = startActivitySafely(client, duration)
        try {
            val outcome = measureSafely(duration)
            val activity = when {
                client == null || context == null || request == null ->
                    ModuleActivityOutcome.Unavailable(ModuleActivityFailure.SERVICE_UNAVAILABLE)
                outcome !is CpuOutcome.Measured ->
                    ModuleActivityOutcome.Unavailable(ModuleActivityFailure.RESULT_NOT_OBSERVED)
                else -> readActivitySafely(client, context, request, outcome.value.pid)
            }
            return PerformanceState.Finished(scenario, outcome, activity)
        } finally {
            if (request != null) client?.clear(request)
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun startActivitySafely(
        client: PerformanceActivityClient?,
        duration: PerformanceDuration,
    ): com.chaners.guiyuan.performance.ActivityRequest? = try {
        client?.start(duration)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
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
    private suspend fun measureSafely(duration: PerformanceDuration): CpuOutcome =
        try {
            measure(duration)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        }

    @MainThread
    private fun finish(completed: Job, scenario: PerformanceScenario) {
        if (job !== completed) return
        job = null
        when (mutableState.value) {
            is PerformanceState.Preparing, is PerformanceState.Running, is PerformanceState.Cancelling ->
                mutableState.value = PerformanceState.Cancelled(scenario)
            else -> Unit
        }
    }
}
