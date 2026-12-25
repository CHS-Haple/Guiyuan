package com.chaners.guiyuan.system

import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.serialization.Serializable

/**
 * Positive loss signals and packet presence only. Absence of a loss marker does not
 * establish coverage, valid incremental state, or complete producer delivery.
 */
@Serializable
internal data class PerfettoTraceInspection(
    val scanComplete: Boolean,
    val lossReported: Boolean,
    val serviceStatsSeen: Boolean,
    val ftraceBundles: Long,
    val frameTimelinePackets: Long,
    val allSourcesStarted: Boolean,
    val tracingDisabled: Boolean,
    val ftraceEventSpanMs: Long? = null,
    val framePacketSpanMs: Long? = null,
    val failedFlushes: Long? = null,
    val finalFlushFailed: Boolean? = null,
    val ftraceLossReported: Boolean? = null,
    val bufferLossReported: Boolean? = null,
    val packetLossReported: Boolean? = null,
    val seizedForBugreport: Boolean? = null,
    val slowFlushReported: Boolean? = null,
    val serviceDiscardedChunksDelta: Long? = null,
    val serviceDiscardedPatchesDelta: Long? = null,
    val serviceInvalidPacketsDelta: Long? = null,
    val kernelOverrunMaxDelta: Long? = null,
    val kernelCommitOverrunMaxDelta: Long? = null,
    val kernelDroppedEventsMaxDelta: Long? = null,
) {
    fun valid(): Boolean = ftraceBundles >= 0L && frameTimelinePackets >= 0L &&
        (ftraceEventSpanMs == null || ftraceEventSpanMs >= 0L) &&
        (framePacketSpanMs == null || framePacketSpanMs >= 0L) &&
        (failedFlushes == null || failedFlushes >= 0L) &&
        listOfNotNull(
            serviceDiscardedChunksDelta, serviceDiscardedPatchesDelta, serviceInvalidPacketsDelta,
            kernelOverrunMaxDelta, kernelCommitOverrunMaxDelta, kernelDroppedEventsMaxDelta,
        ).all { it >= 0L }
}

/**
 * Bounded, post-capture inspection of selected public Perfetto proto fields:
 * Trace.packet, TracePacket, TraceStats.BufferStats, FtraceEventBundle and
 * TracingServiceEvent. No trace processor, decompression or hot-path work.
 */
internal object PerfettoTraceInspector {
    fun inspect(file: File): PerfettoTraceInspection {
        val signals = Signals()
        val length = file.length()
        val complete = if (length !in 1..PerfettoTraceCapture.MAX_BYTES) false else try {
            file.inputStream().buffered().use { input ->
                val reader = Fields(input)
                reader.walk(length) { field, value, end ->
                    require(field == 1 && value == null && end != null)
                    signals.packet(reader, end)
                }
            }
            !signals.skippedCompressed
        } catch (_: IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
        return PerfettoTraceInspection(
            complete, signals.loss, signals.stats, signals.ftrace, signals.frames,
            signals.started, signals.disabled,
            if (complete) signals.ftraceSpan() else null,
            if (complete) signals.frameSpan() else null,
            signals.failedFlushes, signals.finalFlushFailed,
            signals.ftraceLoss.takeIf { complete || it },
            signals.bufferLoss.takeIf { complete || it },
            signals.packetLoss.takeIf { complete || it },
            signals.seized.takeIf { complete || it },
            signals.slowFlush.takeIf { complete || it },
            signals.discardedChunks.delta().takeIf { complete },
            signals.discardedPatches.delta().takeIf { complete },
            signals.invalidPackets.delta().takeIf { complete },
            signals.kernelLoss.overrun.takeIf { complete || (it ?: 0L) > 0L },
            signals.kernelLoss.commitOverrun.takeIf { complete || (it ?: 0L) > 0L },
            signals.kernelLoss.droppedEvents.takeIf { complete || (it ?: 0L) > 0L },
        )
    }

    private class Signals {
        private var bundleLoss = false
        val kernelLoss = KernelLoss()
        val ftraceLoss: Boolean get() = bundleLoss || kernelLoss.observedLoss
        var bufferLoss = false
        var packetLoss = false
        var seized = false
        var slowFlush = false
        val loss: Boolean get() = ftraceLoss || bufferLoss || packetLoss || seized
        val discardedChunks = ObservedCounter()
        val discardedPatches = ObservedCounter()
        val invalidPackets = ObservedCounter()
        var stats = false
        var ftrace = 0L
        var frames = 0L
        var started = false
        var disabled = false
        var skippedCompressed = false
        var failedFlushes: Long? = null
        var finalFlushFailed: Boolean? = null
        private val seenSequences = HashSet<Long>()
        private val ftraceRange = TimestampRange()
        private val frameRange = TimestampRange()
        private var ftraceClock: Long? = null
        private var frameClock: Long? = null
        private var mixedFtraceClocks = false
        private var mixedFrameClocks = false

        fun ftraceSpan(): Long? = if (mixedFtraceClocks) null else ftraceRange.spanMs()
        fun frameSpan(): Long? = if (mixedFrameClocks) null else frameRange.spanMs()

        fun packet(reader: Fields, end: Long) {
            var sequence: Long? = null
            var dropped = 0L
            var first = false
            var packetTimestamp: Long? = null
            var packetClock = 0L
            var frameSeen = false
            var kernelStats: KernelStats? = null
            reader.walk(end) { field, value, child ->
                when (field) {
                    1 -> if (child != null) {
                        ftrace++
                        ftraceBundle(reader, child)
                    }
                    8 -> packetTimestamp = value
                    10 -> sequence = value
                    34 -> if (child != null) kernelStats = readKernelStats(reader, child)
                    35 -> if (child != null) {
                        stats = true
                        traceStats(reader, child)
                    }
                    42 -> dropped = value ?: 0L
                    50, 133 -> if (child != null) skippedCompressed = true
                    58 -> packetClock = value ?: 0L
                    69 -> if (child != null) serviceEvent(reader, child)
                    76 -> if (child != null) {
                        frames++
                        frameSeen = true
                    }
                    87 -> first = value == 1L
                }
            }
            if (frameSeen && packetTimestamp != null) {
                if (frameClock != null && frameClock != packetClock) mixedFrameClocks = true
                frameClock = packetClock
                frameRange.observe(requireNotNull(packetTimestamp))
            }
            // Older services also set the bare loss bit on the first packet.
            // Only a specific cause or a subsequent packet proves a drop here.
            val id = sequence
            if (id != null && id > 0L) kernelStats?.let { kernelLoss.observe(id, it) }
            if (dropped > 1L || (dropped != 0L && !first && id != null && id in seenSequences)) packetLoss = true
            if (id != null && seenSequences.size < 4096) seenSequences.add(id)
        }

        private fun ftraceBundle(reader: Fields, end: Long) {
            val local = TimestampRange()
            var clock = 0L
            reader.walk(end) { field, value, child ->
                when {
                    field == 2 && child != null -> reader.walk(child) { eventField, timestamp, _ ->
                        if (eventField == 1 && timestamp != null) local.observe(timestamp)
                    }
                    field == 3 && value == 1L -> bundleLoss = true
                    field == 4 && child != null -> reader.walk(child) { compactField, _, packed ->
                        if ((compactField == 1 || compactField == 7) && packed != null) {
                            reader.packedDeltaTimestamps(packed, local::observe)
                        }
                    }
                    field == 5 && value != null -> clock = value
                    field == 8 && child != null -> bundleLoss = true
                }
            }
            if (ftraceClock != null && ftraceClock != clock) mixedFtraceClocks = true
            ftraceClock = clock
            ftraceRange.include(local)
        }

        private fun traceStats(reader: Fields, end: Long) {
            reader.walk(end) { field, value, child ->
                when {
                    field == 1 && child != null -> reader.walk(child) { bufferField, count, _ ->
                        if (bufferField in BUFFER_LOSS_FIELDS && count != null && count != 0L) bufferLoss = true
                    }
                    field == 8 && value != null -> discardedChunks.observe(value)
                    field == 9 && value != null -> discardedPatches.observe(value)
                    field == 10 && value != null -> invalidPackets.observe(value)
                    field == 14 && value != null && value >= 0L -> {
                        failedFlushes = maxOf(failedFlushes ?: 0L, value)
                    }
                    field == 15 && value == 2L -> finalFlushFailed = true
                    field == 15 && value == 1L && finalFlushFailed != true -> finalFlushFailed = false
                }
            }
        }

        private fun serviceEvent(reader: Fields, end: Long) {
            reader.walk(end) { field, value, child ->
                when {
                    field == 1 && value == 1L -> started = true
                    field == 5 && value == 1L -> disabled = true
                    field == 6 && value == 1L -> seized = true
                    field == 8 && child != null -> slowFlush = true
                }
            }
        }
    }

    private data class KernelStats(val phase: Long?, val cpus: Map<Long, KernelCounts>)
    private data class KernelCounts(val overrun: Long?, val commitOverrun: Long?, val droppedEvents: Long?)

    private fun readKernelStats(reader: Fields, end: Long): KernelStats {
        var phase: Long? = null
        val cpus = mutableMapOf<Long, KernelCounts>()
        reader.walk(end) { field, value, child ->
            when {
                field == 1 -> phase = value
                field == 2 && child != null -> {
                    val (cpu, counts) = readKernelCpu(reader, child)
                    if (cpu != null && cpu in 0L..4095L && cpus.size < 256) cpus[cpu] = counts
                }
            }
        }
        return KernelStats(phase, cpus)
    }

    private fun readKernelCpu(reader: Fields, end: Long): Pair<Long?, KernelCounts> {
        var cpu: Long? = null
        var overrun: Long? = null
        var commitOverrun: Long? = null
        var dropped: Long? = null
        reader.walk(end) { field, value, _ ->
            when (field) {
                1 -> cpu = value
                3 -> overrun = value
                4 -> commitOverrun = value
                8 -> dropped = value
            }
        }
        return cpu to KernelCounts(overrun, commitOverrun, dropped)
    }

    // START_OF_TRACE and END_OF_TRACE are repeated at each flush. Compare matching
    // producer sequence and CPU only; retain maxima rather than summing repeated deltas.
    private class KernelLoss {
        private val starts = mutableMapOf<Long, KernelStats>()
        var overrun: Long? = null
            private set
        var commitOverrun: Long? = null
            private set
        var droppedEvents: Long? = null
            private set
        val observedLoss: Boolean get() = listOfNotNull(overrun, commitOverrun, droppedEvents).any { it > 0L }

        fun observe(sequence: Long, stats: KernelStats) {
            when (stats.phase) {
                1L -> if (sequence in starts || starts.size < 32) starts[sequence] = stats
                2L -> compare(starts.remove(sequence) ?: return, stats)
            }
        }

        private fun compare(start: KernelStats, end: KernelStats) {
            for ((cpu, after) in end.cpus) {
                val before = start.cpus[cpu] ?: continue
                overrun = maxDelta(overrun, before.overrun, after.overrun)
                commitOverrun = maxDelta(commitOverrun, before.commitOverrun, after.commitOverrun)
                droppedEvents = maxDelta(droppedEvents, before.droppedEvents, after.droppedEvents)
            }
        }

        private fun maxDelta(previous: Long?, start: Long?, end: Long?): Long? {
            if (start == null || end == null || start < 0L || end < start) return previous
            return maxOf(previous ?: 0L, end - start)
        }
    }

    // Service-wide counters can include earlier or concurrent sessions.
    // Compare explicit monotonic observations only, never attribute them to this trace.
    private class ObservedCounter {
        private var first: Long? = null
        private var last: Long? = null
        private var invalid = false

        fun observe(value: Long) {
            val initial = first
            if (value < 0L || (initial != null && value < (last ?: initial))) {
                invalid = true
            } else if (initial == null) {
                first = value
            } else {
                last = value
            }
        }

        fun delta(): Long? {
            if (invalid) return null
            val start = first ?: return null
            return last?.minus(start)
        }
    }

    private class TimestampRange {
        private var lowest: Long? = null
        private var highest: Long? = null

        fun observe(timestamp: Long) {
            if (timestamp < 0L) return
            if (lowest == null || timestamp < requireNotNull(lowest)) lowest = timestamp
            if (highest == null || timestamp > requireNotNull(highest)) highest = timestamp
        }

        fun include(other: TimestampRange) {
            other.lowest?.let(::observe)
            other.highest?.let(::observe)
        }

        fun spanMs(): Long? {
            val first = lowest ?: return null
            val last = highest ?: return null
            return if (last > first) (last - first) / 1_000_000L else null
        }
    }

    private val BUFFER_LOSS_FIELDS = setOf(3, 18, 19, 22)

    /** All length-delimited children are constrained to their parent and skipped once. */
    private class Fields(private val input: InputStream) {
        private var position = 0L

        fun walk(end: Long, visitor: (Int, Long?, Long?) -> Unit) {
            while (position < end) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                val tag = varint(end)
                require(tag in 8L..0xffff_ffffL)
                val field = (tag ushr 3).toInt()
                when ((tag and 7L).toInt()) {
                    0 -> visitor(field, varint(end), null)
                    1 -> skipTo(position + 8L, end)
                    2 -> {
                        val count = varint(end)
                        require(count >= 0L && count <= end - position)
                        val childEnd = position + count
                        visitor(field, null, childEnd)
                        skipTo(childEnd, end)
                    }
                    5 -> skipTo(position + 4L, end)
                    else -> throw IllegalArgumentException("Unsupported protobuf wire type")
                }
            }
            require(position == end)
        }

        fun packedDeltaTimestamps(end: Long, observe: (Long) -> Unit) {
            var previous = 0L
            var first = true
            while (position < end) {
                val next = varint(end)
                require(next >= 0L && next <= Long.MAX_VALUE - previous)
                previous = if (first) next else previous + next
                first = false
                observe(previous)
            }
        }

        private fun varint(end: Long): Long {
            var result = 0L
            for (index in 0..9) {
                require(position < end)
                val byte = input.read()
                if (byte < 0) throw IOException("Truncated protobuf")
                position++
                require(index != 9 || byte <= 1)
                result = result or ((byte and 127).toLong() shl (index * 7))
                if (byte and 128 == 0) return result
            }
            throw IllegalArgumentException("Invalid protobuf varint")
        }

        private fun skipTo(target: Long, parentEnd: Long) {
            require(target in position..parentEnd)
            while (position < target) {
                val skipped = input.skip(target - position)
                if (skipped > 0L) position += skipped
                else {
                    if (input.read() < 0) throw IOException("Truncated protobuf")
                    position++
                }
            }
        }
    }
}
