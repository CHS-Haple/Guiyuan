package com.chaners.guiyuan.system

import android.content.Context
import com.chaners.guiyuan.performance.ActivityRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Test evidence is independent of the diagnostic page's history/clear boundary. */
internal object PerformanceLogReader {
    private const val TIMEOUT_SEC = 10L
    private const val MODULE_FILES =
        "/data/adb/lspd/log/modules_*.log /data/adb/lspd/log.old/modules_*.log"
    private val tokenPattern = Regex("[0-9a-f-]{36}")

    /** Use only validated command arguments. DiagProtocol formats event before sorted fields. */
    internal fun evidencePattern(token: String, pid: Int): String {
        require(tokenPattern.matches(token) && pid > 0)
        val markers = "module[.]loaded|module[.]reloaded|hotReload[.]complete|diagnostics[.]bind"
        val events = "($markers|performance[.]lifecycleStage) |performance[.]activitySummary .*requestToken=$token "
        return "diag schema=[0-9]+ event=($events).*${DiagProtocol.SESSION_ID}=[^[:space:]]+-$pid-[^[:space:]]+([[:space:]]|$)"
    }

    internal fun moduleCommand(token: String, pid: Int): String {
        val pattern = evidencePattern(token, pid)
        val envelope = "[(]com[.]android[.]systemui[)] [[]com[.]chaners[.]guiyuan,CombinedStatus,"
        // Oldest to newest, retaining the existing eight-file search horizon.
        // grep status 1 means no matching lines; other errors cannot certify the read.
        return "files=\$(ls -1tr $MODULE_FILES 2>/dev/null | tail -n 8); " +
            "for f in \$files; do " +
            "grep -E '$envelope.*$pattern' \"\$f\" || { [ \$? -eq 1 ] || exit 1; }; done"
    }

    internal fun logcatCommand(token: String, pid: Int): String =
        "set -o pipefail; logcat -d -b all --pid=$pid -v threadtime -t 3000 " +
            "'CombinedStatus:V' 'LSPosedFramework:V' '*:S' | " +
            "{ grep -E '${evidencePattern(token, pid)}' || [ \$? -eq 1 ]; }"

    suspend fun read(context: Context, request: ActivityRequest, pid: Int): DiagLogReader.Snapshot =
        withContext(Dispatchers.Default) {
            val module = RootShell.execute(context, moduleCommand(request.token, pid), TIMEOUT_SEC)
            val lines = DiagLogReader.filterModuleLines(module.output)
            if (!module.isSuccess || module.truncated || lines.isNotEmpty()) {
                snapshot(DiagLogReader.Source.LspModules, module, lines)
            } else {
                val logcat = RootShell.execute(context, logcatCommand(request.token, pid), TIMEOUT_SEC)
                snapshot(DiagLogReader.Source.LogcatFallback, logcat, DiagLogReader.filterLogcatLines(logcat.output))
            }
        }

    private fun snapshot(source: DiagLogReader.Source, result: RootShell.Result, lines: List<String>) =
        DiagLogReader.Snapshot(source, result, lines, DiagLogSessions.latestSession(lines))
}
