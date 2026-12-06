package com.chaners.guiyuan.system

import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private fun varint(number: Long): ByteArray {
    val bytes = ByteArrayOutputStream()
    var value = number
    while (value > 127L) {
        bytes.write((value and 127L).toInt() or 128)
        value = value ushr 7
    }
    bytes.write(value.toInt())
    return bytes.toByteArray()
}

private fun number(field: Int, value: Long) = varint(field * 8L) + varint(value)
private fun message(field: Int, payload: ByteArray) =
    varint(field * 8L + 2L) + varint(payload.size.toLong()) + payload
private fun packet(payload: ByteArray) = message(1, payload)

private data class KernelCountFixture(val overrun: Long, val commit: Long, val dropped: Long)

private fun kernelStats(phase: Long, sequence: Long, cpu: Long, counts: KernelCountFixture) =
    packet(message(34, number(1, phase) + message(2,
        number(1, cpu) + number(3, counts.overrun) + number(4, counts.commit) + number(8, counts.dropped),
    )) + number(10, sequence))

class PerfettoTraceInspectorTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun inspect(bytes: ByteArray): PerfettoTraceInspection =
        PerfettoTraceInspector.inspect(File(temporary.root, "trace").apply { writeBytes(bytes) })

    @Test
    fun recognizesServiceBufferLossAndProducerPacketPresence() {
        val trace = packet(message(69, number(1, 1))) +
            packet(message(1, number(1, 0))) +
            packet(message(76, byteArrayOf())) +
            packet(message(35, message(1, number(18, 1228)))) +
            packet(message(69, number(5, 1)))
        val result = inspect(trace)
        assertTrue(result.scanComplete)
        assertTrue(result.lossReported)
        assertTrue(result.serviceStatsSeen)
        assertEquals(1L, result.ftraceBundles)
        assertEquals(1L, result.frameTimelinePackets)
        assertTrue(result.allSourcesStarted)
        assertTrue(result.tracingDisabled)
    }

    @Test
    fun firstPacketDropMarkerAloneIsNotEvidenceOfLoss() {
        val first = packet(number(10, 5) + number(42, 1))
        assertFalse(inspect(first).lossReported)
        assertTrue(inspect(first + packet(number(10, 5) + number(42, 1))).lossReported)
        assertTrue(inspect(packet(number(42, 65))).lossReported)
        assertTrue(inspect(packet(message(1, number(3, 1)))).lossReported)
    }

    @Test
    fun serviceCumulativeCountersAreNotCurrentTraceLoss() {
        val start = packet(message(35, number(8, 2) + number(9, 0) + number(10, 0)))
        val unchanged = inspect(start + start)
        assertFalse(unchanged.lossReported)
        assertEquals(0L, unchanged.serviceDiscardedChunksDelta)
        assertEquals(0L, unchanged.serviceDiscardedPatchesDelta)
        assertEquals(0L, unchanged.serviceInvalidPacketsDelta)

        val increased = inspect(start + packet(message(35, number(8, 5) + number(9, 1) + number(10, 3))))
        assertFalse(increased.lossReported)
        assertEquals(3L, increased.serviceDiscardedChunksDelta)
        assertEquals(1L, increased.serviceDiscardedPatchesDelta)
        assertEquals(3L, increased.serviceInvalidPacketsDelta)
        assertEquals(null, inspect(start).serviceDiscardedChunksDelta)
        assertEquals(null, inspect(start + packet(message(35, number(8, 1)))).serviceDiscardedChunksDelta)
        assertEquals(null, inspect(start + packet(message(35, number(9, 0)))).serviceDiscardedChunksDelta)
    }

    @Test
    fun distinguishesLocalLossFromSlowFlush() {
        val buffer = inspect(packet(message(35, message(1, number(3, 1)))))
        assertTrue(buffer.lossReported)
        assertEquals(true, buffer.bufferLossReported)
        assertEquals(false, buffer.ftraceLossReported)
        val ftrace = inspect(packet(message(1, number(3, 1))))
        assertEquals(true, ftrace.ftraceLossReported)
        assertTrue(ftrace.lossReported)
        val packetLoss = inspect(packet(number(42, 65)))
        assertEquals(true, packetLoss.packetLossReported)
        val seized = inspect(packet(message(69, number(6, 1))))
        assertTrue(seized.lossReported)
        assertEquals(true, seized.seizedForBugreport)
        val flush = inspect(packet(message(69, message(8, byteArrayOf()))))
        assertFalse(flush.lossReported)
        assertEquals(true, flush.slowFlushReported)
        val partial = inspect(packet(message(35, number(8, 2))) + byteArrayOf(10, 100, 8))
        assertFalse(partial.scanComplete)
        assertEquals(null, partial.serviceDiscardedChunksDelta)
        assertEquals(null, partial.bufferLossReported)
    }

    @Test
    fun kernelLossUsesMatchingCpuAndSequencePairsWithoutSummingFlushes() {
        val initial = KernelCountFixture(7, 2, 3)
        val increased = KernelCountFixture(9, 3, 6)
        val start = kernelStats(1, 5, 0, initial)
        val unchanged = inspect(start + kernelStats(2, 5, 0, initial))
        assertFalse(unchanged.lossReported)
        assertEquals(0L, unchanged.kernelOverrunMaxDelta)
        assertEquals(0L, unchanged.kernelCommitOverrunMaxDelta)
        assertEquals(0L, unchanged.kernelDroppedEventsMaxDelta)

        val end = kernelStats(2, 5, 0, increased)
        val repeated = inspect(start + end + start + end)
        assertTrue(repeated.lossReported)
        assertEquals(2L, repeated.kernelOverrunMaxDelta)
        assertEquals(1L, repeated.kernelCommitOverrunMaxDelta)
        assertEquals(3L, repeated.kernelDroppedEventsMaxDelta)
        assertEquals(null, inspect(start + kernelStats(2, 6, 0, increased)).kernelOverrunMaxDelta)
        assertEquals(null, inspect(start + kernelStats(2, 5, 1, increased)).kernelOverrunMaxDelta)
        assertEquals(null, inspect(start + kernelStats(2, 5, 0, KernelCountFixture(1, 1, 1))).kernelOverrunMaxDelta)
        assertEquals(null, inspect(start).kernelOverrunMaxDelta)
    }

    @Test
    fun reportsObservedTimestampSpanWithoutMixingClocks() {
        val trace = packet(message(1, message(2, number(1, 1_000_000_000L)))) +
            packet(message(1, message(2, number(1, 4_500_000_000L)))) +
            packet(number(8, 2_000_000_000L) + message(76, byteArrayOf())) +
            packet(message(76, byteArrayOf()) + number(8, 4_000_000_000L))
        val evidence = inspect(trace)
        assertTrue(evidence.scanComplete)
        assertEquals(3500L, evidence.ftraceEventSpanMs)
        assertEquals(2000L, evidence.framePacketSpanMs)
        val mixed = packet(message(1, number(5, 1) + message(2, number(1, 2_000_000_000L)))) +
            packet(message(1, number(5, 2) + message(2, number(1, 8_000_000_000L))))
        assertEquals(null, inspect(mixed).ftraceEventSpanMs)
    }

    @Test
    fun compactSchedulingTimestampsUseAnAbsoluteFirstValueAndThenDeltas() {
        val packed = varint(1_000_000_000L) + varint(3_500_000_000L)
        val evidence = inspect(packet(message(1, message(4, message(1, packed)))))
        assertTrue(evidence.scanComplete)
        assertEquals(3500L, evidence.ftraceEventSpanMs)
    }

    @Test
    fun flushFailuresAreSeparateFromObservedPacketLoss() {
        val evidence = inspect(packet(message(35, number(14, 2) + number(15, 2))))
        assertEquals(2L, evidence.failedFlushes)
        assertEquals(true, evidence.finalFlushFailed)
        assertFalse(evidence.lossReported)
        val laterSuccess = packet(message(35, number(14, 0) + number(15, 1)))
        val combined = inspect(packet(message(35, number(14, 2) + number(15, 2))) + laterSuccess)
        assertEquals(2L, combined.failedFlushes)
        assertEquals(true, combined.finalFlushFailed)
        assertEquals(null, inspect(packet(message(35, number(15, 0)))).finalFlushFailed)
    }

    @Test
    fun malformedOrCompressedTraceCannotClaimCompletedInspection() {
        assertFalse(inspect(byteArrayOf(10, 100, 8)).scanComplete)
        assertFalse(inspect(packet(message(50, byteArrayOf(0)))).scanComplete)
        assertFalse(inspect(packet(message(133, byteArrayOf(0)))).scanComplete)
    }
}
