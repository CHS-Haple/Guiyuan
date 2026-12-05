package com.chaners.guiyuan.system

import android.content.Context
import java.io.File
import java.time.OffsetDateTime
import androidx.annotation.MainThread
import com.chaners.guiyuan.settings.RuntimeSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** App-process owner. All control/state writes are serialized on the main dispatcher. */
internal class PerformanceSession(
    private val measure: suspend (PerformanceDuration, () -> Unit) -> CpuOutcome,
    private val scope: CoroutineScope,
    private val environment: PerformanceSessionEnvironment,
    private val runtime: PerformanceRuntimeAccess? = null,
    private val prepare: suspend (PerformanceProtocol) -> Unit = { delay(it.preparationSeconds * 1_000L) },
    private val historyStore: PerformanceHistoryStore = PerformanceHistoryStore(),
) {
    constructor(
        context: Context,
        activityClient: PerformanceActivityClient,
        config: () -> RuntimeSnapshot,
        externalHostVisible: () -> Boolean,
    ) : this(
        measure = { duration, onWindowStarted ->
            SystemUiCpuSampler.measure(context.applicationContext, duration, onWindowStarted)
        },
        scope = CoroutineScope(Dispatchers.Main.immediate),
        environment = AndroidPerformanceSessionEnvironment(context.applicationContext, config, externalHostVisible),
        runtime = PerformanceRuntimeAccess(context.applicationContext, activityClient),
        historyStore = PerformanceHistoryStore(File(context.filesDir, "performance-history.json")),
    )

    private val mutableState = MutableStateFlow<PerformanceState>(PerformanceState.Idle(planPerformance(PerformanceScenario.IDLE_APP, environment.readTimeout())))
    val state = mutableState.asStateFlow()
    private var job: Job? = null
    private val mutableBusy = MutableStateFlow(false)
    val busy = mutableBusy.asStateFlow()
    private val mutableLastResult = MutableStateFlow<PerformanceResultSnapshot?>(null)
    private var reportContext: PerformanceReportContext? = null
    val lastResult = mutableLastResult.asStateFlow()
    val history = historyStore.state
    private var sessionStartedMs: Long? = null

    private val mutableHistoryBusy = MutableStateFlow(false)
    val historyBusy = mutableHistoryBusy.asStateFlow()

    /** History IO and test admission share the main-thread owner. */
    @MainThread
    suspend fun loadHistory(): Boolean = historyOperation { historyStore.load() }

    @MainThread
    suspend fun deleteHistory(ids: Set<String>): Boolean = historyOperation { historyStore.remove(ids) }

    @MainThread
    suspend fun clearHistory(): Boolean = historyOperation { historyStore.clear() }

    private suspend fun historyOperation(operation: suspend () -> Boolean): Boolean {
        if (busy.value || historyBusy.value) return false
        mutableHistoryBusy.value = true
        try {
            // Commit the bounded disk transaction and publish its state together, even if the page leaves.
            return withContext(NonCancellable) { operation() }
        } finally {
            mutableHistoryBusy.value = false
        }
    }
    private val mutablePhaseTiming = MutableStateFlow<PerformancePhaseTiming?>(null)
    val phaseTiming = mutablePhaseTiming.asStateFlow()

    private fun beginTimedPhase(round: Int, phase: PerformanceTimedPhase, seconds: Int) {
        mutablePhaseTiming.value = PerformancePhaseTiming(round, phase, performanceMonotonicMs(), seconds)
    }

    @MainThread
    fun select(scenario: PerformanceScenario) {
        if (job != null || scenario == mutableState.value.scenario) return
        mutableState.value = PerformanceState.Idle(planPerformance(scenario, environment.readTimeout()))
    }

    @MainThread
    fun selectMode(mode: PerformanceMode) {
        val current = mutableState.value
        if (job != null || current.scenario != PerformanceScenario.IDLE_APP || current.plan.mode == mode) return
        mutableState.value = PerformanceState.Idle(planPerformance(current.scenario, environment.readTimeout(), mode))
    }

    /** Refresh only on an explicit preparation action; never rewrite a completed result. */
    @MainThread
    fun proposedPlan(): PerformancePlan = planPerformance(mutableState.value.scenario, environment.readTimeout(), mutableState.value.plan.mode)

    /** Cheap, read-only checks shared by the preparation page and execution boundaries. */
    @MainThread
    fun preflightIssue(plan: PerformancePlan): PerformanceInterruption? {
        if (plan != proposedPlan()) return PerformanceInterruption.PLAN_CHANGED
        if (plan.protocol == null) return PerformanceInterruption.PROTOCOL_UNAVAILABLE
        if (!environment.interactive()) return PerformanceInterruption.SCREEN_NONINTERACTIVE
        if (plan.mode != PerformanceMode.STANDARD) return null
        val observed = readConditions()
        return when {
            isThermallyBlocked(plan.mode, observed) -> PerformanceInterruption.THERMAL_LIMIT
            observed?.complete != true || readConfig() == null -> PerformanceInterruption.ENVIRONMENT_UNAVAILABLE
            else -> null
        }
    }

    @MainThread
    fun start(expected: PerformancePlan = mutableState.value.plan) {
        if (job != null || historyBusy.value || expected.scenario != mutableState.value.scenario) return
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
        sessionStartedMs = performanceMonotonicMs()
        reportContext = PerformanceReportContext(
            startedAt = OffsetDateTime.now().toString(),
            appIdentity = PerformanceAppIdentity.current(),
            protocolVersion = PerformanceProtocol.VERSION,
        )
        mutableBusy.value = true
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
            environment.observeInterruptions(::interrupt)
        } catch (_: RuntimeException) {
            mutableState.value = PerformanceState.Interrupted(plan, PerformanceInterruption.MONITOR_UNAVAILABLE)
            return
        }
        try {
            if (!checkReady(plan, rounds)) return
            captureReportDevice()
            if (!checkReady(plan, rounds)) return
            if (plan.scenario != PerformanceScenario.IDLE_APP && !environment.requestHome()) {
                mutableState.value = PerformanceState.Interrupted(plan, PerformanceInterruption.HOME_LAUNCH_FAILED)
                return
            }
            runRounds(RoundSeries(plan, protocol, rounds))
        } finally {
            observation.close()
        }
    }

    private suspend fun captureReportDevice() {
        val context = runtime?.context ?: return
        val device = runCatching { RuntimeEnv.resolve(context) }
            .onFailure(::rethrowUserOperationFatal).getOrNull()
        reportContext = reportContext?.copy(device = device)
    }

    private class RoundSeries(
        val plan: PerformancePlan,
        val protocol: PerformanceProtocol,
        val rounds: MutableList<PerformanceRound>,
    ) {
        var initialConfig: RuntimeSnapshot? = null
    }

    private suspend fun runRounds(series: RoundSeries) {
        for (index in 1..series.plan.mode.rounds) {
            if (!prepareRound(series, index)) return
            val observed = observeRound(series, index) ?: return
            if (!recordRound(series, observed)) return
            if (observed.outcome is CpuOutcome.Unavailable) break
        }
        mutableState.value = PerformanceState.Finished(series.plan, series.rounds.toList())
    }

    private suspend fun prepareRound(series: RoundSeries, index: Int): Boolean {
        val plan = series.plan
        mutableState.value = PerformanceState.Preparing(plan, index)
        if (!checkReady(plan, series.rounds)) return false
        beginTimedPhase(index, PerformanceTimedPhase.PREPARATION, series.protocol.preparationSeconds)
        prepare(series.protocol)
        return checkReady(plan, series.rounds, requireHostHidden = true)
    }

    private suspend fun observeRound(series: RoundSeries, index: Int): PerformanceRound? {
        val plan = series.plan
        val before = readConditions()
        if (isThermallyBlocked(plan.mode, before)) {
            interruptSeries(series, PerformanceInterruption.THERMAL_LIMIT)
            return null
        }
        val configBefore = readConfig()
        if (index == 1) series.initialConfig = configBefore
        val issue = checkRoundEnvironment(
            plan, series.rounds.firstOrNull(), before, series.initialConfig, configBefore,
        )
        if (issue != null) {
            interruptSeries(series, issue)
            return null
        }
        mutableState.value = PerformanceState.Running(plan, index)
        var after: PerformanceConditions? = null
        var matched: Boolean? = null
        val sample = sampleSafely(series.protocol.duration, index) {
            if (mutableState.value !is PerformanceState.Running ||
                !checkReady(plan, series.rounds, requireHostHidden = true)) false
            else {
                after = readConditions()
                val configAfter = readConfig()
                matched = if (configBefore != null && configAfter != null) configBefore == configAfter else null
                mutableState.value = PerformanceState.Collecting(plan, index)
                mutablePhaseTiming.value = null
                true
            }
        } ?: return null
        return sample.copy(before = before, after = after, configMatched = matched)
    }

    private fun recordRound(series: RoundSeries, observed: PerformanceRound): Boolean {
        val issue = roundValidationIssue(series.plan.mode, observed)
            ?: series.rounds.firstNotNullOfOrNull { roundIdentityIssue(it, observed) }
        series.rounds += observed.copy(issue = issue)
        if (issue != null) {
            interruptSeries(series, issue)
            return false
        }
        val collecting = mutableState.value as? PerformanceState.Collecting ?: return false
        if (!collecting.stopAfterRound) return true
        val reason = collecting.reason
        if (reason != null) interruptSeries(series, reason)
        else mutableState.value = PerformanceState.Cancelled(series.plan, series.rounds.toList())
        return false
    }

    private fun interruptSeries(series: RoundSeries, reason: PerformanceInterruption) {
        mutableState.value = PerformanceState.Interrupted(series.plan, reason, series.rounds.toList())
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

    private fun isThermallyBlocked(mode: PerformanceMode, observed: PerformanceConditions?): Boolean =
        mode == PerformanceMode.STANDARD &&
            (observed?.thermalStatus ?: -1) >= android.os.PowerManager.THERMAL_STATUS_SEVERE

    private fun readConditions(): PerformanceConditions? = try { environment.conditions() } catch (_: RuntimeException) { null }
    private fun readConfig(): RuntimeSnapshot? = try { environment.config() } catch (_: RuntimeException) { null }

    private fun checkReady(
        plan: PerformancePlan,
        rounds: List<PerformanceRound>,
        requireHostHidden: Boolean = false,
    ): Boolean {
        val reason = when {
            !environment.interactive() -> PerformanceInterruption.SCREEN_NONINTERACTIVE
            proposedPlan() != plan -> PerformanceInterruption.PLAN_CHANGED
            requireHostHidden && plan.scenario != PerformanceScenario.IDLE_APP && environment.externalHostVisible() ->
                PerformanceInterruption.HOST_STILL_VISIBLE
            else -> return true
        }
        mutableState.value = PerformanceState.Interrupted(plan, reason, rounds.toList())
        return false
    }

    private suspend fun sampleSafely(
        duration: PerformanceDuration,
        round: Int,
        closeObservation: () -> Boolean,
    ): PerformanceRound? {
        val client = runtime?.activityClient
        val context = runtime?.context
        if (client == null || context == null) {
            val outcome = measureSafely(duration, round)
            return if (closeObservation()) PerformanceRound(outcome) else null
        }
        return client.withRequest(duration) { request ->
            val outcome = measureSafely(duration, round)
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
    private suspend fun measureSafely(duration: PerformanceDuration, round: Int): CpuOutcome =
        try {
            measure(duration) {
                beginTimedPhase(round, PerformanceTimedPhase.SAMPLING, duration.seconds)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        }

    @MainThread
    private suspend fun finish(completed: Job, plan: PerformancePlan, rounds: List<PerformanceRound>) {
        if (job !== completed) return
        when (val current = mutableState.value) {
            is PerformanceState.Preparing, is PerformanceState.Running, is PerformanceState.Collecting ->
                mutableState.value = PerformanceState.Cancelled(plan, rounds.toList())
            is PerformanceState.Cancelling ->
                mutableState.value = current.reason?.let { PerformanceState.Interrupted(plan, it, rounds.toList()) }
                    ?: PerformanceState.Cancelled(plan, rounds.toList())
            else -> Unit
        }
        mutablePhaseTiming.value = null
        val terminal = mutableState.value
        val context = reportContext?.copy(
            endedAt = OffsetDateTime.now().toString(),
            elapsedMs = sessionStartedMs?.let { (performanceMonotonicMs() - it).coerceAtLeast(0L) },
        )
        try {
            val exportable = PerformanceReport.canExport(terminal)
            val frozenContext = if (exportable && context != null) {
                context.copy(capturedReport = withContext(Dispatchers.Default) {
                    PerformanceReport.build(terminal, reportContext = context)
                })
            } else context
            val result = PerformanceResultSnapshot(terminal, frozenContext)
            mutableLastResult.value = result
            if (exportable) historyStore.append(result)
        } finally {
            reportContext = null
            sessionStartedMs = null
            job = null
            mutableBusy.value = false
        }
    }
}
