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
    private fun isLiveDiagnostic(entry: LogEntry): Boolean {
        val session = runtimeEvents.sessionId ?: return false
        val fromSystemUi =
            entry.hostPkg == "com.android.systemui" ||
                (
                    log.source == DiagLogReader.Source.LogcatFallback &&
                        entry.framework == "logcat" &&
                        entry.tag == "CombinedStatus"
                )
        return entry.structured && fromSystemUi &&
            entry.pid in log.liveSystemUiPids &&
            entry.component == "diagnostics" &&
            entry.fields["sessionId"] == session
    }

    // Only the selected SystemUI generation can confirm that the runtime setting took effect.
    internal fun isRuntimeDetailConfirmed(): Boolean {
        if (level != DiagLevel.Detailed) return false
        var bound = false
        var level: String? = null
        for (entry in entries) {
            if (!isLiveDiagnostic(entry)) continue
            when (entry.event) {
                "diagnostics.bind", "diagnostics.snapshot" -> {
                    bound = entry.state == "ready"
                    level = entry.fields["level"]
                }
                "diagnostics.level" -> {
                    // New level receipts include binding state; older level-only records do not.
                    if (entry.state != null) bound = entry.state == "ready"
                    level = entry.fields["level"]
                }
            }
        }
        return bound && level == "detailed"
    }

    internal fun hasRuntimeHealthReceipt(token: String): Boolean =
        entries.any {
            isLiveDiagnostic(it) && it.event == "diagnostics.snapshot" &&
                it.fields["requestToken"] == token
        }

    companion object {
        // Publish one snapshot so the screen and exported report describe the same runtime session.
        suspend fun capture(context: Context): DiagSnapshot {
            val appCtx = context.applicationContext
            val env = RuntimeEnv.resolve(appCtx)
            val level = DiagRepo(appCtx).current()
            suspend fun readSnapshot(): DiagSnapshot {
                val log = DiagLogReader.read(appCtx)
                val liveSystemUiPids =
                    if (level == DiagLevel.Detailed && log.result.isSuccess && log.sessionLines.isNotEmpty()) {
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
                val (entries, runtimeEvents) =
                    withContext(Dispatchers.Default) {
                        val lines = log.sessionLines
                        lines.map(DiagLogParser::parse) to RuntimeEventSnapshot.fromLines(lines)
                    }

                return DiagSnapshot(
                    env = env,
                    level = level,
                    log = log.copy(liveSystemUiPids = liveSystemUiPids),
                    runtimeEvents = runtimeEvents,
                    entries = entries,
                    capturedAt = OffsetDateTime.now(),
                )
            }

            val app = appCtx as? GyApplication
            if (level != DiagLevel.Detailed || !BuildConfig.RUNTIME_DIAGNOSTICS || app == null) {
                return readSnapshot()
            }
            return app.withDiagnosticsSnapshotRequest { token ->
                val first = readSnapshot()
                // Delivery and log collection can overlap. Re-read at most once if
                // confirmation and the requested receipt are both missing.
                if (token != null && first.log.result.isSuccess &&
                    !first.hasRuntimeHealthReceipt(token) && !first.isRuntimeDetailConfirmed()
                ) {
                    val next = readSnapshot()
                    if (next.log.result.isSuccess) next else first
                } else {
                    first
                }
            }
        }
    }
}
