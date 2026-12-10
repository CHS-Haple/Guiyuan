package com.chaners.guiyuan.system

import android.content.Context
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
    private val stateEntries: List<LogEntry> =
        if (log.clearedAt == null) entries else log.stateSessionLines.map(DiagLogParser::parse)

    internal val stateSessionId: String? =
        if (log.clearedAt == null) runtimeEvents.sessionId
        else log.stateSessionLines.asReversed().firstNotNullOfOrNull { line ->
            DiagProtocol.parse(line)?.fields?.get("sessionId")
        }

    private fun diagnosticEntries(): Sequence<LogEntry> =
        stateEntries.asReversed().asSequence()
            .filter { it.structured && it.component == "diagnostics" }
            .filter { stateSessionId == null || it.fields["sessionId"] == stateSessionId }

    private fun isSystemUiSource(entry: LogEntry): Boolean =
        entry.hostPkg == "com.android.systemui" ||
            (log.source == DiagLogReader.Source.LogcatFallback &&
                entry.framework == "logcat" && entry.tag == "CombinedStatus")

    internal fun observedDiagnosticState(): DiagRuntimeState =
        DiagRuntimeState.read(diagnosticEntries())

    internal fun isRuntimeDetailConfirmed(): Boolean {
        if (level != DiagLevel.Detailed || stateSessionId == null) return false
        val observed = DiagRuntimeState.read(
            diagnosticEntries().filter { it.pid in log.liveSystemUiPids }.filter(::isSystemUiSource),
        )
        return observed.binding == "ready" && observed.level == "detailed"
    }

    companion object {
        // Capture once so the screen and exported report describe the same runtime session.
        suspend fun capture(context: Context): DiagSnapshot {
            val appCtx = context.applicationContext
            val env = RuntimeEnv.resolve(appCtx)
            val level = DiagRepo(appCtx).current()
            val log = DiagLogReader.read(appCtx)
            val liveSystemUiPids =
                if (level == DiagLevel.Detailed && log.result.isSuccess && log.stateSessionLines.isNotEmpty()) {
                    val pidResult = RootShell.execute(
                        context = appCtx,
                        command = "/system/bin/pidof com.android.systemui",
                        timeoutSeconds = 3L,
                    )
                    if (pidResult.isSuccess) {
                        pidResult.output.split(Regex("\\s+"))
                            .filter { pid -> pid.isNotBlank() && pid.all(Char::isDigit) }
                            .toSet()
                    } else {
                        emptySet()
                    }
                } else {
                    emptySet()
                }
            return withContext(Dispatchers.Default) {
                val lines = log.sessionLines
                DiagSnapshot(
                    env = env,
                    level = level,
                    log = log.copy(liveSystemUiPids = liveSystemUiPids),
                    runtimeEvents = RuntimeEventSnapshot.fromLines(lines),
                    entries = lines.map(DiagLogParser::parse),
                    capturedAt = OffsetDateTime.now(),
                )
            }
        }
    }
}

/** Newest-first state receipts; legacy level-only events do not prove binding. */
internal data class DiagRuntimeState(val level: String?, val binding: String?) {
    companion object {
        private val stateEvents = setOf("diagnostics.bind", "diagnostics.snapshot", "diagnostics.level")

        fun read(newestFirst: Sequence<LogEntry>): DiagRuntimeState {
            val states = newestFirst.filter { it.event in stateEvents }
            val level = states.firstOrNull()?.fields?.get("level")
            val binding = states.firstOrNull { entry ->
                entry.event != "diagnostics.level" || entry.state != null
            }?.state
            return DiagRuntimeState(level, binding)
        }
    }
}
