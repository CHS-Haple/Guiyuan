package com.chaners.guiyuan.system

import android.content.Context
import androidx.annotation.MainThread
import com.chaners.guiyuan.settings.RuntimeSnapshot
import java.time.OffsetDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Only historical evidence and its admitted operations are exposed to the UI. */
internal interface PerformanceHistoryAccess {
    val history: StateFlow<PerformanceHistoryState>
    val historyBusy: StateFlow<Boolean>
    @MainThread suspend fun loadHistory(): Boolean
    @MainThread suspend fun deleteHistory(ids: Set<String>): Boolean
    @MainThread suspend fun clearHistory(): Boolean
}

/** Result evidence and history IO share the session's main-thread admission boundary. */
internal class PerformanceSessionResults(
    private val historyStore: PerformanceHistoryStore,
    private val sessionBusy: () -> Boolean,
    private val filesContext: Context? = null,
) : PerformanceHistoryAccess {
    private val mutableLastResult = MutableStateFlow<PerformanceResultSnapshot?>(null)
    val lastResult = mutableLastResult.asStateFlow()
    override val history = historyStore.state
    private val mutableHistoryBusy = MutableStateFlow(false)
    override val historyBusy = mutableHistoryBusy.asStateFlow()

    private var reportContext: PerformanceReportContext? = null
    private var sessionStartedMs: Long? = null

    @MainThread
    fun begin(protocol: PerformanceProtocol) {
        sessionStartedMs = performanceMonotonicMs()
        reportContext = PerformanceReportContext(
            startedAt = OffsetDateTime.now().toString(),
            appIdentity = PerformanceAppIdentity.current(),
            protocolVersion = protocol.version,
        )
    }

    suspend fun captureDevice(context: Context?) {
        if (context == null) return
        val device = runCatching { RuntimeEnv.resolve(context) }
            .onFailure(::rethrowUserOperationFatal).getOrNull()
        reportContext = reportContext?.copy(device = device)
    }

    @MainThread
    fun captureConfig(snapshot: RuntimeSnapshot?) {
        val fingerprint = snapshot?.let {
            runCatching { performanceConfigFingerprint(it) }.onFailure(::rethrowUserOperationFatal).getOrNull()
        }
        reportContext = reportContext?.copy(appConfigFingerprint = fingerprint)
    }

    @MainThread
    suspend fun publish(terminal: PerformanceState) {
        val context = reportContext?.copy(
            endedAt = OffsetDateTime.now().toString(),
            elapsedMs = sessionStartedMs?.let { (performanceMonotonicMs() - it).coerceAtLeast(0L) },
        )
        val exportable = PerformanceReport.canExport(terminal)
        val frozenContext = if (exportable && context != null) {
            context.copy(capturedReport = withContext(Dispatchers.Default) {
                PerformanceReport.build(terminal, reportContext = context)
            })
        } else context
        val result = PerformanceResultSnapshot(terminal, frozenContext)
        mutableLastResult.value = result
        if (exportable && historyStore.append(result)) maintainStoredTraces()
    }

    @MainThread
    fun clearCapture() {
        reportContext = null
        sessionStartedMs = null
    }

    /** Commit the record set first, then reconcile only app-owned raw files. */
    private suspend fun maintainStoredTraces() {
        val context = filesContext ?: return
        if (!history.value.loaded || history.value.failed) return
        val evicted = TraceFiles.overBudgetRecordIds(context, history.value.records)
        if (evicted.isNotEmpty() && !historyStore.remove(evicted)) return
        TraceFiles.pruneUnreferenced(context, history.value.records)
    }

    @MainThread
    override suspend fun loadHistory(): Boolean = historyOperation {
        val loaded = historyStore.load()
        if (loaded) maintainStoredTraces()
        loaded
    }

    @MainThread
    override suspend fun deleteHistory(ids: Set<String>): Boolean = historyOperation {
        val deleted = historyStore.remove(ids)
        if (deleted) {
            if (mutableLastResult.value?.id?.let(ids::contains) == true) mutableLastResult.value = null
            maintainStoredTraces()
        }
        deleted
    }

    @MainThread
    override suspend fun clearHistory(): Boolean = historyOperation {
        val latestStored = mutableLastResult.value?.let { latest ->
            history.value.records.any { it.id == latest.id }
        } == true
        val cleared = historyStore.clear()
        if (cleared) {
            if (latestStored) mutableLastResult.value = null
            maintainStoredTraces()
        }
        cleared
    }

    private suspend fun historyOperation(operation: suspend () -> Boolean): Boolean {
        if (sessionBusy() || historyBusy.value) return false
        mutableHistoryBusy.value = true
        try {
            // Commit the bounded disk transaction and publish its state together, even if the page leaves.
            return withContext(NonCancellable) { operation() }
        } finally {
            mutableHistoryBusy.value = false
        }
    }
}
