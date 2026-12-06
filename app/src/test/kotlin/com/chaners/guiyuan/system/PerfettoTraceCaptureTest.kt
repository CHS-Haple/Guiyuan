package com.chaners.guiyuan.system

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfettoTraceCaptureTest {
    @Test
    fun traceConfigUsesOwnedServiceOutputAndBoundedIndependentBuffers() {
        val owner = PerfettoTraceOwner.create()
        val config = PerfettoTraceCapture.config(owner, PerformanceDuration.EXTENDED)
        assertTrue(config.contains("duration_ms: 80000"))
        assertTrue(config.contains("write_into_file: true"))
        assertTrue(config.contains("output_path: \"${owner.path}\""))
        assertTrue(config.contains("file_write_period_ms: 1000"))
        assertTrue(config.contains("max_file_size_bytes: 268435456"))
        assertTrue(config.contains("compact_sched { enabled: true }"))
        assertTrue(config.contains("target_buffer: 0"))
        assertTrue(config.contains("target_buffer: 1"))
        assertTrue(config.contains("target_buffer: 2"))
        assertTrue(config.contains("sched/sched_switch"))
        assertTrue(config.contains("sched/sched_waking"))
        assertTrue(config.contains("atrace_apps: \"com.android.systemui\""))
        assertTrue(config.contains("name: \"android.surfaceflinger.frametimeline\""))
        assertTrue(config.contains("scan_all_processes_on_start: true"))
        assertTrue(PerfettoTraceCapture.config(owner, null).contains("duration_ms: 600000"))
        assertEquals(20_000, PerfettoTraceCapture.DURATION_MS)
    }

    @Test
    fun traceOwnerOnlyAcceptsGeneratedVersionFourUuidAndScopesEveryCommand() {
        val owner = PerfettoTraceOwner.create()
        assertEquals(owner.token, PerfettoTraceOwner.parse(owner.token)?.token)
        assertEquals(null, PerfettoTraceOwner.parse("../other"))
        assertEquals(null, PerfettoTraceOwner.parse("'; rm -rf /"))
        assertTrue(owner.startCommand(null).contains("--detach=${owner.key}"))
        assertTrue(owner.stopCommand().contains("--attach=${owner.key} --stop"))
        assertTrue(owner.readCommand().contains(owner.path))
        assertTrue(owner.removeCommand().contains(owner.path))
        assertFalse(owner.stopCommand().contains("killall"))
    }

    @Test
    fun nativeStopRequiresRecognizedCliEvidence() {
        fun result(code: Int, output: String) = RootShell.Result(code, output, false, null)
        assertEquals(TraceStopReason.SAMPLE_ENDED, nativeTraceStopReason(result(0, "")))
        assertEquals(TraceStopReason.FLUSH_FAILED, nativeTraceStopReason(result(0, "Final flush unsuccessful.")))
        assertEquals(TraceStopReason.ATTACH_UNAVAILABLE, nativeTraceStopReason(result(2, "Session re-attach failed. Check service logs for details")))
        assertEquals(null, nativeTraceStopReason(result(2, "su failed")))
        assertEquals(null, nativeTraceStopReason(result(0, "Service error: disconnected")))
        assertEquals(null, nativeTraceStopReason(result(0, "").copy(timedOut = true)))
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
        assertTrue(valid.copy(readback = TraceReadbackEvidence(0, false)).valid())
        assertFalse(valid.copy(readback = TraceReadbackEvidence(13, false)).valid())
        assertFalse(valid.copy(readback = TraceReadbackEvidence(null, true)).valid())
        assertTrue(PerfettoTraceReceipt(
            TraceCaptureStatus.PROCESS_FAILED, 1L, 2L,
            exitCode = 0, readback = TraceReadbackEvidence(13, false, "Permission denied"),
        ).valid())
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
