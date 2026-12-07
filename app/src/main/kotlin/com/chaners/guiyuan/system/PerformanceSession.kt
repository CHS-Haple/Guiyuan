package com.chaners.guiyuan.system

import android.content.Context
import java.io.File
import androidx.annotation.MainThread
import com.chaners.guiyuan.settings.RuntimeSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** App-process owner. All control/state writes are serialized on the main dispatcher. */
internal class PerformanceSession(
    measure: suspend (PerformanceDuration, () -> Unit) -> CpuOutcome,
    private val scope: CoroutineScope,
    private val environment: PerformanceSessionEnvironment,
    private val runtime: PerformanceRuntimeAccess? = null,
    private val prepare: suspend (PerformanceProtocol) -> Unit = { delay(it.preparationSeconds * 1_000L) },
    historyStore: PerformanceHistoryStore = PerformanceHistoryStore(),
    measureManual: suspend (() -> Unit, suspend () -> Unit) -> CpuOutcome = { started, end ->
        started(); end(); CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
    },
) {
    constructor(
        context: Context,
        activityClient: PerformanceActivityClient,
        config: () -> RuntimeSnapshot,
    ) : this(
        measure = { duration, onWindowStarted ->
            SystemUiCpuSampler.measure(context.applicationContext, duration, onWindowStarted)
        },
        scope = CoroutineScope(Dispatchers.Main.immediate),
        environment = AndroidPerformanceSessionEnvironment(context.applicationContext, config),
        runtime = PerformanceRuntimeAccess(context.applicationContext, activityClient),
        historyStore = PerformanceHistoryStore(File(context.filesDir, "performance-history.json")),
        measureManual = { started, end -> SystemUiCpuSampler.measureManual(context.applicationContext, started, end) },
    )

    private val checks = PerformanceSessionChecks(environment)
    private val mutableTracePhase = MutableStateFlow(TraceExecutionPhase.WAITING)
    val tracePhase = mutableTracePhase.asStateFlow()
    private val sampler = PerformanceRoundSampler(measure, runtime, measureManual) { mutableTracePhase.value = it }
    private val mutableState = MutableStateFlow<PerformanceState>(PerformanceState.Idle(planPerformance(PerformanceScenario.IDLE_APP, environment.readTimeout())))
    val state = mutableState.asStateFlow()
    private var job: Job? = null
    private var manualStop: CompletableDeferred<Unit>? = null
    private var observedEnvironmentChanges: MutableSet<PerformanceInterruption>? = null
    private var foreground: ForegroundRequest? = null

    private class ForegroundRequest(val token: String, val ready: CompletableDeferred<Boolean>)
    private val mutableBusy = MutableStateFlow(false)
    val busy = mutableBusy.asStateFlow()
    private val results = PerformanceSessionResults(historyStore, { busy.value }, runtime?.context)
    val lastResult = results.lastResult
    val historyAccess: PerformanceHistoryAccess = results

    private val mutablePhaseTiming = MutableStateFlow<PerformancePhaseTiming?>(null)
    val phaseTiming = mutablePhaseTiming.asStateFlow()

    @MainThread
    fun select(scenario: PerformanceScenario) {
        if (job != null || scenario !in PerformanceScenario.selectable || scenario == mutableState.value.scenario) return
        mutableState.value = PerformanceState.Idle(planPerformance(scenario, environment.readTimeout(), systemTrace = mutableState.value.plan.systemTrace))
    }

    @MainThread
    fun selectMode(mode: PerformanceMode) {
        val current = mutableState.value
        if (job != null || current.scenario != PerformanceScenario.IDLE_APP || current.plan.mode == mode) return
        mutableState.value = PerformanceState.Idle(planPerformance(current.scenario, environment.readTimeout(), mode, current.plan.systemTrace))
    }

    @MainThread
    fun selectSystemTrace(enabled: Boolean) {
        val current = mutableState.value.plan
        if (job != null || current.systemTrace == enabled) return
        mutableState.value = PerformanceState.Idle(current.copy(systemTrace = enabled))
    }

    /** Refresh only on an explicit preparation action; never rewrite a completed result. */
    @MainThread
    fun proposedPlan(): PerformancePlan = mutableState.value.plan.let { plan ->
        planPerformance(plan.scenario, environment.readTimeout(), plan.mode, plan.systemTrace)
    }

    /** Cheap, read-only checks shared by the preparation page and execution boundaries. */
    @MainThread
    fun preflightIssue(plan: PerformancePlan): PerformanceInterruption? = checks.preflightIssue(plan, ::proposedPlan)

    /** Read-only service/scope check, not a claim that a running module received a lease. */
    suspend fun canCollectModuleActivity(): Boolean = runtime?.activityClient?.canRequest() == true

    @MainThread
    fun start(expected: PerformancePlan = mutableState.value.plan) {
        if (job != null || historyAccess.historyBusy.value || expected.scenario != mutableState.value.scenario) return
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
        manualStop = if (protocol.manual) CompletableDeferred() else null
        observedEnvironmentChanges = if (expected.recordsPowerChanges) linkedSetOf() else null
        results.begin(protocol)
        mutableTracePhase.value = TraceExecutionPhase.WAITING
        mutableBusy.value = true
        mutableState.value = PerformanceState.Preparing(expected)
        val series = RoundSeries(expected, protocol, mutableListOf())
        val next = scope.launch(start = CoroutineStart.LAZY) {
            series.run()
        }
        job = next
        // Also runs when a lazy coroutine is cancelled before its body starts.
        next.invokeOnCompletion { scope.launch { series.finish(next) } }
        next.start()
    }

    @MainThread
    fun rejectStart(plan: PerformancePlan, reason: PerformanceInterruption) {
        if (job == null && proposedPlan() == plan) mutableState.value = PerformanceState.Interrupted(plan, reason)
    }

    /** A normal finish releases endpoints without cancelling their acquisition job. */
    @MainThread
    fun finishManual() {
        if (mutableState.value !is PerformanceState.Running) return
        val signal = manualStop ?: return
        val timing = mutablePhaseTiming.value ?: return
        if (signal.isCompleted || timing.endedMs != null || timing.phase != PerformanceTimedPhase.SAMPLING) return
        mutablePhaseTiming.value = timing.copy(endedMs = performanceMonotonicMs())
        signal.complete(Unit)
    }

    @MainThread
    fun manualConnectionLost() {
        if (manualStop != null) interrupt(PerformanceInterruption.MODULE_CONNECTION_LOST)
    }

    @MainThread
    fun acceptsForeground(token: String): Boolean = foreground?.token == token && job != null

    @MainThread
    fun foregroundReady(token: String, ready: Boolean) {
        foreground?.takeIf { it.token == token }?.ready?.complete(ready)
    }

    @MainThread
    fun foregroundLost(token: String) {
        if (foreground?.token == token) interrupt(PerformanceInterruption.BACKGROUND_UNAVAILABLE)
    }

    private suspend fun acquireForeground(): Boolean {
        val context = runtime?.context ?: return true
        val request = ForegroundRequest(UUID.randomUUID().toString(), CompletableDeferred())
        foreground = request
        try {
            PerformanceCaptureService.start(context, request.token)
        } catch (_: RuntimeException) {
            return false
        }
        return withTimeoutOrNull(5_000L) { request.ready.await() } == true
    }

    private fun releaseForeground() {
        if (foreground == null) return
        foreground = null
        runtime?.context?.let { context ->
            try {
                PerformanceCaptureService.stop(context)
            } catch (_: RuntimeException) {
                // The module lease still expires if the app or service is lost.
            }
        }
    }

    @MainThread
    fun cancel() = stop(null)

    @MainThread
    fun interrupt(reason: PerformanceInterruption) {
        val changes = observedEnvironmentChanges
        if (changes != null && mutableState.value.plan.recordsEnvironmentChange(reason)) {
            // Record from session start to the endpoint boundary, including transient changes.
            val current = mutableState.value
            if (current is PerformanceState.Preparing || current is PerformanceState.Running) changes.add(reason)
            return
        }
        stop(reason)
    }

    private fun stop(reason: PerformanceInterruption?) {
        if (reason == null && manualStop?.isCompleted == true) return
        val active = job ?: return
        val current = mutableState.value
        if (current is PerformanceState.Collecting) {
            mutableState.value = current.stopNext(reason)
            return
        }
        if (current !is PerformanceState.Running && current !is PerformanceState.Preparing) return
        if (manualStop != null) mutablePhaseTiming.value = mutablePhaseTiming.value?.let {
            if (it.endedMs == null) it.copy(endedMs = performanceMonotonicMs()) else it
        }
        mutableState.value = PerformanceState.Cancelling(current.plan, reason)
        active.cancel()
    }

    /** One job owns this series; writes still go through the session's private state. */
    private inner class RoundSeries(
        val plan: PerformancePlan,
        val protocol: PerformanceProtocol,
        val rounds: MutableList<PerformanceRound>,
    ) {
        private var initialConfig: RuntimeSnapshot? = null

        suspend fun run() {
            val observation = try {
                environment.observeInterruptions(::interrupt)
            } catch (_: RuntimeException) {
                mutableState.value = PerformanceState.Interrupted(plan, PerformanceInterruption.MONITOR_UNAVAILABLE)
                return
            }
            try {
                if (!checkReady()) return
                if (protocol.manual && !acquireForeground()) {
                    interruptSeries(PerformanceInterruption.BACKGROUND_UNAVAILABLE)
                    return
                }
                results.captureDevice(runtime?.context)
                if (!checkReady()) return
                runRounds()
            } finally {
                observation.close()
            }
        }

        private fun beginTimedPhase(round: Int, phase: PerformanceTimedPhase, seconds: Int?) {
            mutablePhaseTiming.value = PerformancePhaseTiming(round, phase, performanceMonotonicMs(), seconds)
        }

        private suspend fun runRounds() {
            for (index in 1..plan.mode.rounds) {
                if (!prepareRound(index)) return
                val observed = observeRound(index) ?: return
                if (!recordRound(observed)) return
                if (observed.outcome is CpuOutcome.Unavailable) break
            }
            mutableState.value = PerformanceState.Finished(plan, rounds.toList())
        }

        private suspend fun prepareRound(index: Int): Boolean {
            mutableTracePhase.value = TraceExecutionPhase.WAITING
            mutableState.value = PerformanceState.Preparing(plan, index)
            if (!checkReady()) return false
            mutablePhaseTiming.value = null
            if (protocol.preparationSeconds > 0) {
                beginTimedPhase(index, PerformanceTimedPhase.PREPARATION, protocol.preparationSeconds)
            }
            prepare(protocol)
            return checkReady()
        }

        private suspend fun observeRound(index: Int): PerformanceRound? {
            val before = checks.readConditions()
            if (checks.isThermallyBlocked(plan.mode, before)) {
                interruptSeries(PerformanceInterruption.THERMAL_LIMIT)
                return null
            }
            val configBefore = checks.readConfig()
            if (index == 1) {
                initialConfig = configBefore
                results.captureConfig(configBefore)
            }
            val issue = checks.checkRoundEnvironment(
                plan, rounds.firstOrNull(), before, initialConfig, configBefore,
            )
            if (issue != null) {
                interruptSeries(issue)
                return null
            }
            mutablePhaseTiming.value = null
            mutableState.value = PerformanceState.Running(plan, index)
            var after: PerformanceConditions? = null
            var matched: Boolean? = null
            fun closeObservation(): Boolean {
                if (mutableState.value !is PerformanceState.Running || !checkReady()) return false
                after = checks.readConditions()
                val configAfter = checks.readConfig()
                matched = if (configBefore != null && configAfter != null) configBefore == configAfter else null
                mutableState.value = PerformanceState.Collecting(plan, index)
                mutablePhaseTiming.value = if (protocol.manual) mutablePhaseTiming.value?.let {
                    if (it.endedMs == null) it.copy(endedMs = performanceMonotonicMs()) else it
                } else null
                return true
            }
            val duration = protocol.duration
            val started = { beginTimedPhase(index, PerformanceTimedPhase.SAMPLING, duration?.seconds) }
            val sample = if (duration == null) {
                sampler.sampleManual(requireNotNull(manualStop), started, trace = plan.requestsTrace, closeObservation = ::closeObservation)
            } else {
                sampler.sample(
                    duration,
                    exploratory = plan.scenario.exploratory,
                    trace = plan.requestsTrace,
                    onWindowStarted = started,
                    closeObservation = ::closeObservation,
                )
            }
            if (sample == null) {
                if (protocol.manual && mutableState.value is PerformanceState.Running) {
                    interruptSeries(PerformanceInterruption.MODULE_CONNECTION_LOST)
                }
                return null
            }
            return sample.copy(
                before = before, after = after, configMatched = matched,
                observedEnvironmentChanges = observedEnvironmentChanges?.toList(),
            )
        }

        private fun recordRound(observed: PerformanceRound): Boolean {
            val issue = observed.issue ?: roundValidationIssue(plan.mode, observed, protocol.allowsEnvironmentChanges)
                ?: rounds.firstNotNullOfOrNull { roundIdentityIssue(it, observed) }
            rounds += observed.copy(issue = issue)
            // A completed final observation is not an early termination merely because
            // its endpoints or identity cannot be combined with other rounds.
            if (issue != null && (observed.issue != null || rounds.size < plan.mode.rounds)) {
                interruptSeries(issue)
                return false
            }
            val collecting = mutableState.value as? PerformanceState.Collecting ?: return false
            if (!collecting.stopAfterRound) return true
            val reason = collecting.reason
            if (reason != null) interruptSeries(reason)
            else mutableState.value = PerformanceState.Cancelled(plan, rounds.toList())
            return false
        }

        private fun interruptSeries(reason: PerformanceInterruption) {
            mutableState.value = PerformanceState.Interrupted(plan, reason, rounds.toList())
        }

        private fun checkReady(): Boolean {
            val reason = checks.readinessIssue(plan, ::proposedPlan) ?: return true
            mutableState.value = PerformanceState.Interrupted(plan, reason, rounds.toList())
            return false
        }

        @MainThread
        suspend fun finish(completed: Job) {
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
            try {
                results.publish(mutableState.value)
            } finally {
                results.clearCapture()
                mutableTracePhase.value = TraceExecutionPhase.WAITING
                manualStop = null
                observedEnvironmentChanges = null
                releaseForeground()
                job = null
                mutableBusy.value = false
            }
        }
    }
}
