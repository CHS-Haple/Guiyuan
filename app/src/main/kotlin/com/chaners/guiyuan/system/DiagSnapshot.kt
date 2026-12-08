package com.chaners.guiyuan.system

import android.content.Context
import com.chaners.guiyuan.BuildConfig
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.settings.DiagLevel
import com.chaners.guiyuan.settings.DiagRepo
import java.time.OffsetDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class DiagSnapshot(
    val env: RuntimeEnv,
    val level: DiagLevel,
    val log: DiagLogReader.Snapshot,
    val runtimeEvents: RuntimeEventSnapshot,
    val entries: List<LogEntry>,
    val capturedAt: OffsetDateTime,
) {
    // The report may describe historical evidence; only live evidence confirms application.
    internal fun observedDiagnosticState(): DiagRuntimeState =
        DiagRuntimeState.read(diagnosticEntries())

    private fun diagnosticEntries(): Sequence<LogEntry> {
        val session = runtimeEvents.sessionId
        return entries.asReversed().asSequence()
            .filter { it.structured && it.component == "diagnostics" }
            .filter { session == null || it.fields["sessionId"] == session }
    }

    private fun liveDiagnosticEntries(): Sequence<LogEntry> {
        if (runtimeEvents.sessionId == null) return emptySequence()
        return diagnosticEntries()
            .filter { it.pid in log.liveSystemUiPids }
            .filter(::isSystemUiSource)
    }

    private fun isSystemUiSource(entry: LogEntry): Boolean {
        if (entry.hostPkg == "com.android.systemui") return true
        if (log.source != DiagLogReader.Source.LogcatFallback) return false
        return entry.framework == "logcat" && entry.tag == "CombinedStatus"
    }

    internal fun isRuntimeDetailConfirmed(): Boolean {
        if (level != DiagLevel.Detailed) return false
        val observed = DiagRuntimeState.read(liveDiagnosticEntries())
        return observed.binding == "ready" && observed.level == "detailed"
    }

    internal fun hasRuntimeHealthReceipt(token: String): Boolean =
        liveDiagnosticEntries().any {
            it.event == "diagnostics.snapshot" && it.fields["requestToken"] == token
        }

    companion object {
        // Publish one snapshot so the screen and exported report describe the same runtime session.
        suspend fun capture(context: Context): DiagSnapshot {
            val appCtx = context.applicationContext
            val env = RuntimeEnv.resolve(appCtx)
            val level = DiagRepo(appCtx).current()
            val app = appCtx as? GyApplication
            if (level != DiagLevel.Detailed || !BuildConfig.RUNTIME_DIAGNOSTICS || app == null) {
                return readSnapshot(appCtx, env, level)
            }
            return app.withDiagnosticsSnapshotRequest { token ->
                captureRequestedSnapshot(appCtx, env, level, token)
            }
        }

        private suspend fun captureRequestedSnapshot(
            context: Context,
            env: RuntimeEnv,
            level: DiagLevel,
            token: String?,
        ): DiagSnapshot {
            val first = readSnapshot(context, env, level)
            if (token == null || !first.log.result.isSuccess) return first
            if (first.hasRuntimeHealthReceipt(token) || first.isRuntimeDetailConfirmed()) return first

            // Delivery and log collection can overlap. A second successful read
            // replaces the first; a failed retry must not discard collected evidence.
            val next = readSnapshot(context, env, level)
            return if (next.log.result.isSuccess) next else first
        }

        private suspend fun readSnapshot(
            context: Context,
            env: RuntimeEnv,
            level: DiagLevel,
        ): DiagSnapshot {
            val log = DiagLogReader.read(context)
            val pids = resolveLivePids(context, log, level)
            val (entries, runtimeEvents) = withContext(Dispatchers.Default) {
                val lines = log.sessionLines
                lines.map(DiagLogParser::parse) to RuntimeEventSnapshot.fromLines(lines)
            }
            return DiagSnapshot(
                env = env,
                level = level,
                log = log.copy(liveSystemUiPids = pids),
                runtimeEvents = runtimeEvents,
                entries = entries,
                capturedAt = OffsetDateTime.now(),
            )
        }

        private suspend fun resolveLivePids(
            context: Context,
            log: DiagLogReader.Snapshot,
            level: DiagLevel,
        ): Set<String> {
            if (level != DiagLevel.Detailed || !log.result.isSuccess) return emptySet()
            if (log.sessionLines.isEmpty()) return emptySet()
            val result = RootShell.execute(
                context = context,
                command = "/system/bin/pidof com.android.systemui",
                timeoutSeconds = 3L,
            )
            if (!result.isSuccess) return emptySet()
            return result.output.split(Regex("\\s+"))
                .filter { pid -> pid.isNotBlank() && pid.all(Char::isDigit) }
                .toSet()
        }
    }
}

/** One newest-first interpretation for both the report and live confirmation. */
internal data class DiagRuntimeState(val level: String?, val binding: String?) {
    companion object {
        fun read(newestFirst: Sequence<LogEntry>): DiagRuntimeState {
            val states = newestFirst.filter { entry ->
                entry.event == "diagnostics.bind" ||
                    entry.event == "diagnostics.snapshot" ||
                    entry.event == "diagnostics.level"
            }
            // The latest state receipt supersedes older level evidence even if its
            // level is missing. Legacy level-only receipts do not supersede binding.
            val level = states.firstOrNull()?.fields?.get("level")
            val binding = states.firstOrNull { entry ->
                entry.event != "diagnostics.level" || entry.state != null
            }?.state
            return DiagRuntimeState(level, binding)
        }
    }
}
