package com.chaners.guiyuan.system

import android.content.Context
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.delay

// One user-initiated sample pair. No background sampler or SystemUI hook.
internal object SystemUiCpuSampler {
    private const val SAMPLE_WINDOW_MS = 5_000L
    private const val READ_TIMEOUT_SECONDS = 3L
    private const val READ_COMMAND =
        "set -- \$(/system/bin/pidof com.android.systemui 2>/dev/null); " +
            "[ \"\$#\" -eq 1 ] || exit 2; " +
            "pid=\"\$1\"; case \"\$pid\" in *[!0-9]*|'') exit 3;; esac; " +
            "printf 'pid=%s\\n' \"\$pid\"; " +
            "/system/bin/cat \"/proc/\$pid/stat\" || exit 4; " +
            "/system/bin/head -n 1 /proc/stat || exit 5"

    internal data class Reading(
        val pid: Int,
        val startTicks: Long,
        val processTicks: Long,
        val systemTicks: Long,
    )

    internal data class Measurement(
        val pid: Int,
        val elapsedMs: Long,
        val cpuSharePercent: Double,
        val processCpuMs: Long?,
    )

    internal enum class Failure {
        READ_UNAVAILABLE,
        PROCESS_RESTARTED,
        INVALID_COUNTERS,
    }

    internal sealed interface Outcome {
        data class Measured(val value: Measurement) : Outcome
        data class Unavailable(val reason: Failure) : Outcome
    }

    suspend fun measure(context: Context): Outcome {
        val first = read(context) ?: return Outcome.Unavailable(Failure.READ_UNAVAILABLE)
        val startedNs = SystemClock.elapsedRealtimeNanos()
        delay(SAMPLE_WINDOW_MS)
        val second = read(context) ?: return Outcome.Unavailable(Failure.READ_UNAVAILABLE)
        val elapsedNs = SystemClock.elapsedRealtimeNanos() - startedNs
        val hertz = runCatching { Os.sysconf(OsConstants._SC_CLK_TCK) }
            .getOrNull()?.takeIf { it > 0L }
        return calculate(first, second, elapsedNs, hertz)
    }

    private suspend fun read(context: Context): Reading? {
        val result = RootShell.execute(
            context = context,
            command = READ_COMMAND,
            timeoutSeconds = READ_TIMEOUT_SECONDS,
        )
        return if (result.isSuccess && !result.truncated) parse(result.output) else null
    }

    // /proc/<pid>/stat: fields 14/15 are user/system CPU; field 22 identifies
    // the process generation. /proc/stat counts total CPU across all cores.
    internal fun parse(output: String): Reading? {
        val lines = output.lineSequence().filter(String::isNotBlank).toList()
        if (lines.size != 3) return null
        val pid = lines[0].removePrefix("pid=").takeIf { lines[0].startsWith("pid=") }
            ?.toIntOrNull()?.takeIf { it > 0 } ?: return null

        val stat = lines[1]
        val open = stat.indexOf('(')
        val close = stat.lastIndexOf(')')
        if (open < 1 || close <= open || stat.substring(0, open).trim() != pid.toString()) return null
        val fields = stat.substring(close + 1).trim().split(Regex("\\s+"))
        if (fields.size < 20) return null
        val userTicks = fields[11].toLongOrNull() ?: return null
        val kernelTicks = fields[12].toLongOrNull() ?: return null
        val startTicks = fields[19].toLongOrNull() ?: return null
        if (userTicks < 0L || kernelTicks < 0L || startTicks <= 0L ||
            userTicks > Long.MAX_VALUE - kernelTicks) return null

        val cpu = lines[2].trim().split(Regex("\\s+"))
        if (cpu.size < 9 || cpu[0] != "cpu") return null
        var systemTicks = 0L
        // Guest columns repeat time already included in user/nice; exclude them.
        for (i in 1..8) {
            val ticks = cpu[i].toLongOrNull() ?: return null
            if (ticks < 0L || ticks > Long.MAX_VALUE - systemTicks) return null
            systemTicks += ticks
        }
        return Reading(pid, startTicks, userTicks + kernelTicks, systemTicks)
    }

    internal fun calculate(
        first: Reading,
        second: Reading,
        elapsedNs: Long,
        ticksPerSecond: Long?,
    ): Outcome {
        if (first.pid != second.pid || first.startTicks != second.startTicks) {
            return Outcome.Unavailable(Failure.PROCESS_RESTARTED)
        }
        val processDelta = second.processTicks - first.processTicks
        val systemDelta = second.systemTicks - first.systemTicks
        if (elapsedNs <= 0L || processDelta < 0L || systemDelta <= 0L || processDelta > systemDelta) {
            return Outcome.Unavailable(Failure.INVALID_COUNTERS)
        }
        val cpuMs = ticksPerSecond?.takeIf { it > 0L }?.let { hertz ->
            if (processDelta <= Long.MAX_VALUE / 1_000L) processDelta * 1_000L / hertz else null
        }
        return Outcome.Measured(
            Measurement(
                pid = second.pid,
                elapsedMs = elapsedNs / 1_000_000L,
                cpuSharePercent = processDelta.toDouble() / systemDelta.toDouble() * 100.0,
                processCpuMs = cpuMs,
            ),
        )
    }
}
