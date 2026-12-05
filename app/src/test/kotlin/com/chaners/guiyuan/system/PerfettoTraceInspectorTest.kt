package com.chaners.guiyuan.system

import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PerfettoTraceInspectorTest {
    @get:Rule val temporary = TemporaryFolder()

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
    fun malformedOrCompressedTraceCannotClaimCompletedInspection() {
        assertFalse(inspect(byteArrayOf(10, 100, 8)).scanComplete)
        assertFalse(inspect(packet(message(50, byteArrayOf(0)))).scanComplete)
        assertFalse(inspect(packet(message(133, byteArrayOf(0)))).scanComplete)
    }
}
