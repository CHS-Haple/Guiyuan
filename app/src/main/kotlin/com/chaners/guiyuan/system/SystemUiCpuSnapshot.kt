package com.chaners.guiyuan.system

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

internal enum class PerformanceDuration(val seconds: Int) {
    QUICK(15),
    STANDARD(30),
    EXTENDED(60),
}

internal data class CpuSnapshot(
    val pid: Int,
    val startTicks: Long,
    val processTicks: Long,
    val systemTicks: Long,
    val rssPages: Long?,
    val threads: Int?,
)

internal data class TimedCpuSnapshot(
    val counters: CpuSnapshot,
    val beforeMs: Long,
    val afterMs: Long,
    val uptimeBeforeMs: Long,
    val uptimeAfterMs: Long,
) {
    val midpointMs: Long get() = beforeMs + (afterMs - beforeMs) / 2L
    val uncertaintyMs: Long get() = afterMs - beforeMs
}

@Serializable
internal data class CpuMeasurement(
    val pid: Int,
    val startTicks: Long,
    val elapsedMs: Long,
    val readUncertaintyMs: Long,
    val cpuSharePercent: Double,
    val processCpuMs: Long?,
    val coreEquivalentPercent: Double?,
    val rssBeforeBytes: Long?,
    val rssAfterBytes: Long?,
    val threadsBefore: Int?,
    val threadsAfter: Int?,
    val startElapsedMs: Long? = null,
    val endElapsedMs: Long? = null,
)

@Serializable
internal enum class CpuFailure {
    READ_UNAVAILABLE,
    PROCESS_RESTARTED,
    INVALID_COUNTERS,
    TIMING_UNCERTAIN,
}

@Serializable
internal sealed interface CpuOutcome {
    @Serializable
    @SerialName("measured")
    data class Measured(val value: CpuMeasurement) : CpuOutcome
    @Serializable
    @SerialName("unavailable")
    data class Unavailable(val reason: CpuFailure) : CpuOutcome
}

private val whitespace = Regex("\\s+")

/** Linux proc_pid_stat(5): after comm, field 3 is index zero. */
internal fun parseCpuSnapshot(output: String): CpuSnapshot? {
    val lines = output.lineSequence().filter(String::isNotBlank).take(4).toList()
    if (lines.size != 3) return null
    val pid = parsePidLine(lines[0]) ?: return null
    val fields = processStatFields(lines[1], pid) ?: return null
    val processTicks = readProcessTicks(fields) ?: return null
    val startTicks = fields.getOrNull(19)?.toLongOrNull()?.takeIf { it > 0L } ?: return null
    val systemTicks = readSystemTicks(lines[2]) ?: return null
    return CpuSnapshot(
        pid = pid,
        startTicks = startTicks,
        processTicks = processTicks,
        systemTicks = systemTicks,
        rssPages = fields.getOrNull(21)?.toLongOrNull()?.takeIf { it >= 0L },
        threads = fields.getOrNull(17)?.toIntOrNull()?.takeIf { it > 0 },
    )
}

private fun parsePidLine(line: String): Int? =
    line.takeIf { it.startsWith("pid=") }
        ?.substringAfter('=')
        ?.toIntOrNull()
        ?.takeIf { it > 0 }

private fun processStatFields(stat: String, pid: Int): List<String>? {
    val open = stat.indexOf('(')
    val close = stat.lastIndexOf(')')
    if (open < 1 || close <= open) return null
    if (stat.substring(0, open).trim() != pid.toString()) return null
    return stat.substring(close + 1).trim().split(whitespace)
}

private fun readProcessTicks(fields: List<String>): Long? {
    val user = fields.getOrNull(11)?.toLongOrNull() ?: return null
    val kernel = fields.getOrNull(12)?.toLongOrNull() ?: return null
    return if (user >= 0L && kernel >= 0L && user <= Long.MAX_VALUE - kernel) user + kernel else null
}

private fun readSystemTicks(line: String): Long? {
    val fields = line.trim().split(whitespace)
    if (fields.size < 9 || fields[0] != "cpu") return null
    var total = 0L
    // Guest columns repeat time already included in user/nice.
    for (index in 1..8) {
        val ticks = fields[index].toLongOrNull() ?: return null
        if (ticks < 0L || ticks > Long.MAX_VALUE - total) return null
        total += ticks
    }
    return total
}

/** Bracket both read operations; reject excessive timing uncertainty or suspend. */
internal fun calculateCpuMeasurement(
    first: TimedCpuSnapshot,
    second: TimedCpuSnapshot,
    duration: PerformanceDuration?,
    hertz: Long?,
    pageSize: Long?,
): CpuOutcome {
    val from = first.counters
    val to = second.counters
    if (from.pid != to.pid || from.startTicks != to.startTicks) {
        return CpuOutcome.Unavailable(CpuFailure.PROCESS_RESTARTED)
    }
    if (!validSampleTiming(first, second, duration)) {
        return CpuOutcome.Unavailable(CpuFailure.TIMING_UNCERTAIN)
    }
    val processDelta = to.processTicks - from.processTicks
    val systemDelta = to.systemTicks - from.systemTicks
    if (processDelta < 0L || systemDelta <= 0L || processDelta > systemDelta) {
        return CpuOutcome.Unavailable(CpuFailure.INVALID_COUNTERS)
    }
    val elapsed = second.midpointMs - first.midpointMs
    val cpuMs = safeScale(processDelta, 1_000L)?.let { ticks ->
        hertz?.takeIf { it > 0L }?.let { ticks / it }
    }
    return CpuOutcome.Measured(
        CpuMeasurement(
            pid = to.pid,
            startTicks = to.startTicks,
            elapsedMs = elapsed,
            readUncertaintyMs = first.uncertaintyMs + second.uncertaintyMs,
            cpuSharePercent = processDelta.toDouble() / systemDelta * 100.0,
            processCpuMs = cpuMs,
            coreEquivalentPercent = cpuMs?.let { it.toDouble() / elapsed * 100.0 },
            rssBeforeBytes = safeScale(from.rssPages, pageSize),
            rssAfterBytes = safeScale(to.rssPages, pageSize),
            threadsBefore = from.threads,
            threadsAfter = to.threads,
            startElapsedMs = first.midpointMs,
            endElapsedMs = second.midpointMs,
        ),
    )
}

private fun safeScale(value: Long?, factor: Long?): Long? {
    if (value == null || factor == null) return null
    if (value < 0L || factor <= 0L) return null
    if (value > Long.MAX_VALUE / factor) return null
    return value * factor
}

private fun validSampleTiming(
    first: TimedCpuSnapshot,
    second: TimedCpuSnapshot,
    duration: PerformanceDuration?,
): Boolean {
    val elapsed = second.midpointMs - first.midpointMs
    if (elapsed <= 0L) return false
    val requested = duration?.seconds?.times(1_000L)
    if (requested != null && elapsed !in requested..(requested + 2_000L)) return false
    val readBudget = (requested ?: elapsed) / 20L
    if (first.uncertaintyMs < 0L || second.uncertaintyMs < 0L) return false
    if (first.uncertaintyMs + second.uncertaintyMs > readBudget) return false

    val suspended = (second.afterMs - first.beforeMs) -
        (second.uptimeAfterMs - first.uptimeBeforeMs)
    return suspended in -20L..250L
}
