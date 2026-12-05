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

internal sealed interface PerformanceState {
    val plan: PerformancePlan
    val scenario: PerformanceScenario get() = plan.scenario

    data class Idle(override val plan: PerformancePlan) : PerformanceState
    data class Preparing(override val plan: PerformancePlan) : PerformanceState
    data class Running(override val plan: PerformancePlan) : PerformanceState
    data class Cancelling(override val plan: PerformancePlan, val reason: PerformanceInterruption? = null) : PerformanceState
    data class Cancelled(override val plan: PerformancePlan) : PerformanceState
    data class Interrupted(override val plan: PerformancePlan, val reason: PerformanceInterruption) : PerformanceState
    data class Finished(
        override val plan: PerformancePlan,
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
    private val prepare: suspend (PerformanceProtocol) -> Unit = { delay(it.preparationSeconds * 1_000L) },
    private val readTimeout: () -> Long? = { 120_000L },
    private val interactive: () -> Boolean = { true },
    private val observeScreenOff: (() -> Unit) -> AutoCloseable = { AutoCloseable {} },
) {
    constructor(context: Context, activityClient: PerformanceActivityClient) : this(
        measure = { SystemUiCpuSampler.measure(context.applicationContext, it) },
        scope = CoroutineScope(Dispatchers.Main.immediate),
        activityClient = activityClient,
        applicationContext = context.applicationContext,
        readTimeout = { PerformanceEnvironment.screenOffTimeoutMs(context.applicationContext) },
        interactive = { PerformanceEnvironment.isInteractive(context.applicationContext) },
        observeScreenOff = { callback -> PerformanceEnvironment.observeScreenOff(context.applicationContext, callback) },
    )

    private val mutableState = MutableStateFlow<PerformanceState>(PerformanceState.Idle(planPerformance(PerformanceScenario.IDLE_APP, readTimeout())))
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    @MainThread
    fun select(scenario: PerformanceScenario) {
        if (job != null || scenario == mutableState.value.scenario) return
        mutableState.value = PerformanceState.Idle(planPerformance(scenario, readTimeout()))
    }

    /** Refresh only on an explicit preparation action; never rewrite a completed result. */
    @MainThread
    fun proposedPlan(): PerformancePlan = planPerformance(mutableState.value.scenario, readTimeout())

    @MainThread
    fun start(expected: PerformancePlan = mutableState.value.plan) {
        if (job != null || expected.scenario != mutableState.value.scenario) return
        val current = proposedPlan()
        val protocol = expected.protocol
        if (current != expected) {
            mutableState.value = PerformanceState.Interrupted(current, PerformanceInterruption.PLAN_CHANGED)
            return
        }
        if (protocol == null) {
            mutableState.value = PerformanceState.Interrupted(current, PerformanceInterruption.PROTOCOL_UNAVAILABLE)
            return
        }
        mutableState.value = PerformanceState.Preparing(expected)
        val next = scope.launch(start = CoroutineStart.LAZY) {
            runObserved(expected, protocol)
        }
        job = next
        // Also runs when a lazy coroutine is cancelled before its body starts.
        next.invokeOnCompletion { scope.launch { finish(next, expected) } }
        next.start()
    }

    @MainThread
    fun cancel() = stop(null)

    @MainThread
    fun interrupt(reason: PerformanceInterruption) = stop(reason)

    private fun stop(reason: PerformanceInterruption?) {
        val active = job ?: return
        val current = mutableState.value
        if (current !is PerformanceState.Running && current !is PerformanceState.Preparing) return
        mutableState.value = PerformanceState.Cancelling(current.plan, reason)
        active.cancel()
    }

    private suspend fun runObserved(plan: PerformancePlan, protocol: PerformanceProtocol) {
        val observation = try {
            observeScreenOff { interrupt(PerformanceInterruption.SCREEN_NONINTERACTIVE) }
        } catch (_: RuntimeException) {
            mutableState.value = PerformanceState.Interrupted(plan, PerformanceInterruption.MONITOR_UNAVAILABLE)
            return
        }
        try {
            if (!checkInteractive(plan)) return
            prepare(protocol)
            if (!checkInteractive(plan)) return
            if (proposedPlan() != plan) {
                mutableState.value = PerformanceState.Interrupted(plan, PerformanceInterruption.PLAN_CHANGED)
                return
            }
            mutableState.value = PerformanceState.Running(plan)
            val finished = sampleSafely(plan, protocol.duration)
            if (mutableState.value is PerformanceState.Running && checkInteractive(plan)) {
                mutableState.value = if (proposedPlan() == plan) finished
                else PerformanceState.Interrupted(plan, PerformanceInterruption.PLAN_CHANGED)
            }
        } finally {
            observation.close()
        }
    }

    private fun checkInteractive(plan: PerformancePlan): Boolean {
        if (interactive()) return true
        mutableState.value = PerformanceState.Interrupted(plan, PerformanceInterruption.SCREEN_NONINTERACTIVE)
        return false
    }

    private suspend fun sampleSafely(plan: PerformancePlan, duration: PerformanceDuration): PerformanceState.Finished {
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
            return PerformanceState.Finished(plan, outcome, activity)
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
    private fun finish(completed: Job, plan: PerformancePlan) {
        if (job !== completed) return
        job = null
        when (val current = mutableState.value) {
            is PerformanceState.Preparing, is PerformanceState.Running ->
                mutableState.value = PerformanceState.Cancelled(plan)
            is PerformanceState.Cancelling ->
                mutableState.value = current.reason?.let { PerformanceState.Interrupted(plan, it) }
                    ?: PerformanceState.Cancelled(plan)
            else -> Unit
        }
    }
}
