package com.chaners.guiyuan.system

import android.content.Context
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import kotlinx.coroutines.delay

/** Two read-only snapshots, never a persistent root process or polling loop. */
internal object SystemUiCpuSampler {
    private const val READ_TIMEOUT_SECONDS = 3L
    private const val READ_COMMAND =
        "set -- \$(/system/bin/pidof com.android.systemui 2>/dev/null); " +
            "[ \"\$#\" -eq 1 ] || exit 2; " +
            "pid=\"\$1\"; case \"\$pid\" in *[!0-9]*|'') exit 3;; esac; " +
            "name=\$(/system/bin/tr '\\000' '\\n' < \"/proc/\$pid/cmdline\" | /system/bin/head -n 1); " +
            "[ \"\$name\" = com.android.systemui ] || exit 3; " +
            "printf 'pid=%s\\n' \"\$pid\"; " +
            "/system/bin/cat \"/proc/\$pid/stat\" || exit 4; " +
            "/system/bin/head -n 1 /proc/stat || exit 5; " +
            "[ \"\$(/system/bin/pidof com.android.systemui 2>/dev/null)\" = \"\$pid\" ] || exit 6"

    suspend fun measure(context: Context, duration: PerformanceDuration, onWindowStarted: () -> Unit = {}): CpuOutcome {
        return measureWindow(context, duration, onWindowStarted) { delay(duration.seconds * 1_000L) }
    }

    /** The caller owns the explicit completion signal; only two CPU reads are performed. */
    suspend fun measureManual(
        context: Context,
        onWindowStarted: () -> Unit,
        awaitEnd: suspend () -> Unit,
    ): CpuOutcome = measureWindow(context, null, onWindowStarted, awaitEnd)

    private suspend fun measureWindow(
        context: Context,
        duration: PerformanceDuration?,
        onWindowStarted: () -> Unit,
        awaitEnd: suspend () -> Unit,
    ): CpuOutcome {
        val hertz = positiveSysconf(OsConstants._SC_CLK_TCK)
        val pageSize = positiveSysconf(OsConstants._SC_PAGESIZE)
        val first = read(context)
        if (first == null && duration != null) return CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        onWindowStarted()
        awaitEnd()
        if (first == null) return CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        val second = read(context) ?: return CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)
        return calculateCpuMeasurement(first, second, duration, hertz, pageSize)
    }

    /** A permission prompt or failed read must occur before the timed workload. */
    suspend fun canRead(context: Context): Boolean = read(context, timeoutSeconds = 15L) != null

    /** Separate endpoint identity witness when an exploratory CPU window is unusable. */
    suspend fun currentIdentity(context: Context): CpuSnapshot? = read(context)?.counters

    private fun positiveSysconf(name: Int): Long? =
        runCatching { Os.sysconf(name) }.getOrNull()?.takeIf { it > 0L }

    private suspend fun read(context: Context, timeoutSeconds: Long = READ_TIMEOUT_SECONDS): TimedCpuSnapshot? {
        val before = SystemClock.elapsedRealtime()
        val uptimeBefore = SystemClock.uptimeMillis()
        val result = RootShell.execute(
            context = context,
            command = READ_COMMAND,
            timeoutSeconds = timeoutSeconds,
        )
        val uptimeAfter = SystemClock.uptimeMillis()
        val after = SystemClock.elapsedRealtime()
        if (!result.isSuccess || result.truncated) return null
        val counters = parseCpuSnapshot(result.output) ?: return null
        return TimedCpuSnapshot(counters, before, after, uptimeBefore, uptimeAfter)
    }
}
