package com.chaners.guiyuan.system

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfettoTraceCaptureTest {
    @Test
    fun traceConfigIsFixedAndFiniteAndRequestsGenuineSystemSources() {
        val config = PerfettoTraceCapture.config
        // Android's Environment directory constants are verified on-device, not in JVM stubs.
        assertTrue(config.contains("duration_ms: 20000"))
        assertFalse(config.contains("//"))
        assertFalse(config.contains("write_into_file"))
        assertTrue(config.contains("size_kb: 32768 fill_policy: DISCARD"))
        assertFalse(config.contains("write_into_file: true"))
        assertFalse(config.contains("file_write_period_ms"))
        assertFalse(config.contains("max_file_size_bytes"))
        assertTrue(config.contains("sched/sched_switch"))
        assertTrue(config.contains("sched/sched_waking"))
        assertTrue(config.contains("atrace_apps: \"com.android.systemui\""))
        assertTrue(config.contains("name: \"android.surfaceflinger.frametimeline\""))
        assertTrue(config.contains("scan_all_processes_on_start: true"))
        assertEquals(20_000, PerfettoTraceCapture.DURATION_MS)
    }

    @Test
    fun rejectedServiceStartIsNotMisreportedAsInvalidFileFormat() {
        assertEquals(
            TraceCaptureStatus.START_REJECTED,
            PerfettoTraceCapture.invalidTraceStatus(
                "Service error: EnableTracing IPC request rejected. This is likely due to a loss of the traced connection",
            ),
        )
        assertEquals(TraceCaptureStatus.INVALID_OUTPUT, PerfettoTraceCapture.invalidTraceStatus(null))
        assertEquals(
            TraceCaptureStatus.INVALID_OUTPUT,
            PerfettoTraceCapture.invalidTraceStatus("Unable to decode trace packets"),
        )
        assertTrue(PerfettoTraceReceipt(
            TraceCaptureStatus.START_REJECTED, 1L, 2L,
            exitCode = 0, stderrExcerpt = "EnableTracing IPC request rejected",
        ).valid())
    }

    private fun packet(size: Int): ByteArray {
        require(size in 1..127)
        return byteArrayOf(0x0A, size.toByte()) + ByteArray(size) { 0x08 }
    }

    @Test
    fun structuralAdmissionRejectsTextTruncatedAndMalformedOuterPackets() {
        val file = File.createTempFile("guiyuan-trace-test-", ".perfetto-trace")
        try {
            file.writeBytes(packet(126))
            assertTrue(PerfettoTraceCapture.validOutput(file))
            file.writeBytes(packet(120) + packet(120))
            assertTrue(PerfettoTraceCapture.validOutput(file))
            file.writeBytes(packet(126) + byteArrayOf(0x0A, 0x10, 0x08))
            assertFalse(PerfettoTraceCapture.validOutput(file))
            file.writeBytes(byteArrayOf(0x0A, 0xFF.toByte(), 0xFF.toByte()) + ByteArray(255))
            assertFalse(PerfettoTraceCapture.validOutput(file))
            file.writeBytes(ByteArray(256) { 0x01 })
            assertFalse(PerfettoTraceCapture.validOutput(file))
            file.writeText("perfetto: failed to attach to source")
            assertFalse(PerfettoTraceCapture.validOutput(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun savedReceiptValidationDoesNotPretendToValidateProducers() {
        val valid = PerfettoTraceReceipt(TraceCaptureStatus.SAVED, 1L, 2L,
            "Guiyuan-Trace-build-id.perfetto-trace", 512L)
        assertTrue(valid.valid())
        assertFalse(valid.copy(bytes = null).valid())
        assertTrue(valid.copy(sha256 = "0".repeat(64)).valid())
        assertFalse(valid.copy(sha256 = "g".repeat(64)).valid())
        assertFalse(valid.copy(sha256 = "0".repeat(63)).valid())
        assertFalse(valid.copy(savedName = "../Guiyuan-Trace-test.perfetto-trace").valid())
        assertFalse(valid.copy(commandEndedBootNs = 0L).valid())
        assertFalse(valid.copy(status = TraceCaptureStatus.SAVE_FAILED).valid())
        assertFalse(valid.copy(commandStartedBootNs = null).valid())
        assertFalse(valid.copy(commandEndedBootNs = null).valid())
        assertTrue(PerfettoTraceReceipt(TraceCaptureStatus.START_FAILED, null, null).valid())
        assertTrue(PerfettoTraceReceipt(TraceCaptureStatus.PROCESS_FAILED, 1L, 2L,
            exitCode = 13, stderrExcerpt = "Permission denied").valid())
        assertFalse(PerfettoTraceReceipt(TraceCaptureStatus.PROCESS_FAILED, 1L, 2L,
            stderrExcerpt = "bad" + 10.toChar() + "output").valid())
        assertFalse(PerfettoTraceReceipt(TraceCaptureStatus.PROCESS_FAILED, 1L, 2L,
            stderrExcerpt = "x".repeat(513)).valid())
    }
}
