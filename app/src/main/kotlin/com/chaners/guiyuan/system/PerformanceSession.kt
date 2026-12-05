package com.chaners.guiyuan.system

import android.content.Context
import com.chaners.guiyuan.settings.RuntimeSnapshot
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
    data class Preparing(override val plan: PerformancePlan, val round: Int = 1) : PerformanceState
    data class Running(override val plan: PerformancePlan, val round: Int = 1) : PerformanceState
    data class Collecting(
        override val plan: PerformancePlan,
        val round: Int,
        val stopAfterRound: Boolean = false,
        val reason: PerformanceInterruption? = null,
    ) : PerformanceState {
        fun stopNext(reason: PerformanceInterruption?): Collecting =
            if (round >= plan.mode.rounds || stopAfterRound) this
            else copy(stopAfterRound = true, reason = reason)
    }
    data class Cancelling(override val plan: PerformancePlan, val reason: PerformanceInterruption? = null) : PerformanceState
    data class Cancelled(override val plan: PerformancePlan, val rounds: List<PerformanceRound> = emptyList()) : PerformanceState
    data class Interrupted(override val plan: PerformancePlan, val reason: PerformanceInterruption, val rounds: List<PerformanceRound> = emptyList()) : PerformanceState
    data class Finished(
        override val plan: PerformancePlan,
        val rounds: List<PerformanceRound>,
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
    private val observeInterruptions: ((PerformanceInterruption) -> Unit) -> AutoCloseable = { AutoCloseable {} },
    private val conditions: () -> PerformanceConditions? = { null },
    private val config: () -> RuntimeSnapshot? = { null },
    private val requestHome: () -> Boolean = { true },
    private val externalHostVisible: () -> Boolean = { false },
) {
    constructor(
        context: Context,
        activityClient: PerformanceActivityClient,
        config: () -> RuntimeSnapshot,
        externalHostVisible: () -> Boolean,
    ) : this(
        measure = { SystemUiCpuSampler.measure(context.applicationContext, it) },
        scope = CoroutineScope(Dispatchers.Main.immediate),
        activityClient = activityClient,
        applicationContext = context.applicationContext,
        readTimeout = { PerformanceEnvironment.screenOffTimeoutMs(context.applicationContext) },
        interactive = { PerformanceEnvironment.isInteractive(context.applicationContext) },
        observeInterruptions = { callback -> PerformanceEnvironment.observeInterruptions(context.applicationContext, callback) },
        conditions = { PerformanceEnvironment.snapshot(context.applicationContext) },
        config = config,
        requestHome = { PerformanceEnvironment.requestHome(context.applicationContext) },
        externalHostVisible = externalHostVisible,
    )

    private val mutableState = MutableStateFlow<PerformanceState>(PerformanceState.Idle(planPerformance(PerformanceScenario.IDLE_APP, readTimeout())))
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    @MainThread
    fun select(scenario: PerformanceScenario) {
        if (job != null || scenario == mutableState.value.scenario) return
        mutableState.value = PerformanceState.Idle(planPerformance(scenario, readTimeout()))
    }

    @MainThread
    fun selectMode(mode: PerformanceMode) {
        val current = mutableState.value
        if (job != null || current.scenario != PerformanceScenario.IDLE_APP || current.plan.mode == mode) return
        mutableState.value = PerformanceState.Idle(planPerformance(current.scenario, readTimeout(), mode))
    }

    /** Refresh only on an explicit preparation action; never rewrite a completed result. */
    @MainThread
    fun proposedPlan(): PerformancePlan = planPerformance(mutableState.value.scenario, readTimeout(), mutableState.value.plan.mode)

    /** Cheap, read-only checks shared by the preparation Sheet and execution boundaries. */
    @MainThread
    fun preflightIssue(plan: PerformancePlan): PerformanceInterruption? {
        if (plan != proposedPlan()) return PerformanceInterruption.PLAN_CHANGED
        if (plan.protocol == null) return PerformanceInterruption.PROTOCOL_UNAVAILABLE
        if (!interactive()) return PerformanceInterruption.SCREEN_NONINTERACTIVE
        if (plan.mode != PerformanceMode.STANDARD) return null
        val observed = readConditions()
        return when {
            (observed?.thermalStatus ?: -1) >= android.os.PowerManager.THERMAL_STATUS_SEVERE -> PerformanceInterruption.THERMAL_LIMIT
            observed?.complete != true || readConfig() == null -> PerformanceInterruption.ENVIRONMENT_UNAVAILABLE
            else -> null
        }
    }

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
        val rounds = mutableListOf<PerformanceRound>()
        val next = scope.launch(start = CoroutineStart.LAZY) {
            runObserved(expected, protocol, rounds)
        }
        job = next
        // Also runs when a lazy coroutine is cancelled before its body starts.
        next.invokeOnCompletion { scope.launch { finish(next, expected, rounds) } }
        next.start()
    }

    @MainThread
    fun rejectStart(plan: PerformancePlan, reason: PerformanceInterruption) {
        if (job == null && proposedPlan() == plan) mutableState.value = PerformanceState.Interrupted(plan, reason)
    }

    /** Returning to Guiyuan invalidates an external workload, not app-idle. */
    @MainThread
    fun onExternalHostVisible() {
        if (mutableState.value.scenario != PerformanceScenario.IDLE_APP) {
            interrupt(PerformanceInterruption.HOST_RETURNED)
        }
    }

    @MainThread
    fun cancel() = stop(null)

    @MainThread
    fun interrupt(reason: PerformanceInterruption) = stop(reason)

    private fun stop(reason: PerformanceInterruption?) {
        val active = job ?: return
        val current = mutableState.value
        if (current is PerformanceState.Collecting) {
            mutableState.value = current.stopNext(reason)
            return
        }
        if (current !is PerformanceState.Running && current !is PerformanceState.Preparing) return
        mutableState.value = PerformanceState.Cancelling(current.plan, reason)
        active.cancel()
    }

    private suspend fun runObserved(plan: PerformancePlan, protocol: PerformanceProtocol, rounds: MutableList<PerformanceRound>) {
        val observation = try {
            observeInterruptions(::interrupt)
        } catch (_: RuntimeException) {
            mutableState.value = PerformanceState.Interrupted(plan, PerformanceInterruption.MONITOR_UNAVAILABLE)
            return
        }
        try {
            if (!checkReady(plan, rounds)) return
            if (plan.scenario != PerformanceScenario.IDLE_APP && !requestHome()) {
                mutableState.value = PerformanceState.Interrupted(plan, PerformanceInterruption.HOME_LAUNCH_FAILED)
                return
            }
            var initialConfig: RuntimeSnapshot? = null
            for (index in 1..plan.mode.rounds) {
                mutableState.value = PerformanceState.Preparing(plan, index)
                if (!checkReady(plan, rounds)) return
                prepare(protocol)
                if (!checkReady(plan, rounds, requireHostHidden = true)) return
                val before = readConditions()
                if (plan.mode == PerformanceMode.STANDARD && (before?.thermalStatus ?: -1) >= android.os.PowerManager.THERMAL_STATUS_SEVERE) {
                    mutableState.value = PerformanceState.Interrupted(plan, PerformanceInterruption.THERMAL_LIMIT, rounds.toList())
                    return
                }
                val configBefore = readConfig()
                if (index == 1) initialConfig = configBefore
                val issueBefore = checkRoundEnvironment(plan, rounds.firstOrNull(), before, initialConfig, configBefore)
                if (issueBefore != null) {
                    mutableState.value = PerformanceState.Interrupted(plan, issueBefore, rounds.toList())
                    return
                }
                mutableState.value = PerformanceState.Running(plan, index)
                var after: PerformanceConditions? = null
                var matched: Boolean? = null
                val sample = sampleSafely(protocol.duration) {
                    if (mutableState.value !is PerformanceState.Running ||
                        !checkReady(plan, rounds, requireHostHidden = true)) false
                    else {
                        after = readConditions()
                        val configAfter = readConfig()
                        matched = if (configBefore != null && configAfter != null) configBefore == configAfter else null
                        mutableState.value = PerformanceState.Collecting(plan, index)
                        true
                    }
                } ?: return
                val issue = when {
                    matched == false -> PerformanceInterruption.ENVIRONMENT_CHANGED
                    before != null && after?.let(before::changedFrom) == true -> PerformanceInterruption.ENVIRONMENT_CHANGED
                    plan.mode == PerformanceMode.STANDARD && (matched != true || before?.complete != true || after?.complete != true) ->
                        PerformanceInterruption.ENVIRONMENT_UNAVAILABLE
                    else -> rounds.firstNotNullOfOrNull { roundIdentityIssue(it, sample) }
                }
                rounds += sample.copy(before = before, after = after, configMatched = matched, issue = issue)
                if (issue != null) {
                    mutableState.value = PerformanceState.Interrupted(plan, issue, rounds.toList())
                    return
                }
                val collecting = mutableState.value as? PerformanceState.Collecting ?: return
                if (collecting.stopAfterRound) {
                    mutableState.value = collecting.reason?.let { PerformanceState.Interrupted(plan, it, rounds.toList()) }
                        ?: PerformanceState.Cancelled(plan, rounds.toList())
                    return
                }
                if (sample.outcome is CpuOutcome.Unavailable) break
            }
            mutableState.value = PerformanceState.Finished(plan, rounds.toList())
        } finally {
            observation.close()
        }
    }

    private fun checkRoundEnvironment(
        plan: PerformancePlan,
        first: PerformanceRound?,
        before: PerformanceConditions?,
        initialConfig: RuntimeSnapshot?,
        configBefore: RuntimeSnapshot?,
    ): PerformanceInterruption? = when {
        plan.mode == PerformanceMode.STANDARD && (before?.complete != true || configBefore == null) ->
            PerformanceInterruption.ENVIRONMENT_UNAVAILABLE
        first != null && (before == null || first.before?.matches(before) != true || initialConfig != configBefore) ->
            PerformanceInterruption.ENVIRONMENT_CHANGED
        else -> null
    }

    private fun readConditions(): PerformanceConditions? = try { conditions() } catch (_: RuntimeException) { null }
    private fun readConfig(): RuntimeSnapshot? = try { config() } catch (_: RuntimeException) { null }

    private fun checkReady(
        plan: PerformancePlan,
        rounds: List<PerformanceRound>,
        requireHostHidden: Boolean = false,
    ): Boolean {
        val reason = when {
            !interactive() -> PerformanceInterruption.SCREEN_NONINTERACTIVE
            proposedPlan() != plan -> PerformanceInterruption.PLAN_CHANGED
            requireHostHidden && plan.scenario != PerformanceScenario.IDLE_APP && externalHostVisible() ->
                PerformanceInterruption.HOST_STILL_VISIBLE
            else -> return true
        }
        mutableState.value = PerformanceState.Interrupted(plan, reason, rounds.toList())
        return false
    }

    private suspend fun sampleSafely(
        duration: PerformanceDuration,
        closeObservation: () -> Boolean,
    ): PerformanceRound? {
        val client = activityClient
        val context = applicationContext
        if (client == null || context == null) {
            val outcome = measureSafely(duration)
            return if (closeObservation()) PerformanceRound(outcome) else null
        }
        return client.withRequest(duration) { request ->
            val outcome = measureSafely(duration)
            if (request != null && outcome is CpuOutcome.Measured) client.awaitObservationEnd(request)
            if (!closeObservation()) return@withRequest null
            val activity = when {
                request == null -> ModuleActivityOutcome.Unavailable(ModuleActivityFailure.SERVICE_UNAVAILABLE)
                outcome !is CpuOutcome.Measured -> ModuleActivityOutcome.Unavailable(ModuleActivityFailure.RESULT_NOT_OBSERVED)
                else -> readActivitySafely(client, context, request, outcome.value.pid)
            }
            PerformanceRound(outcome, activity)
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
    private suspend fun measureSafely(duration: PerformanceDuration): CpuOutcome =
        try {
            measure(duration)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        }

    @MainThread
    private fun finish(completed: Job, plan: PerformancePlan, rounds: List<PerformanceRound>) {
        if (job !== completed) return
        job = null
        when (val current = mutableState.value) {
            is PerformanceState.Preparing, is PerformanceState.Running, is PerformanceState.Collecting ->
                mutableState.value = PerformanceState.Cancelled(plan, rounds.toList())
            is PerformanceState.Cancelling ->
                mutableState.value = current.reason?.let { PerformanceState.Interrupted(plan, it, rounds.toList()) }
                    ?: PerformanceState.Cancelled(plan, rounds.toList())
            else -> Unit
        }
    }
}
