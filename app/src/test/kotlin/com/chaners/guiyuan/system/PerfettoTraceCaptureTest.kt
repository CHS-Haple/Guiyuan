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
        assertTrue(config.contains("duration_ms: 20000"))
        assertTrue(config.contains("size_kb: 8192 fill_policy: DISCARD"))
        assertTrue(config.contains("sched/sched_switch"))
        assertTrue(config.contains("sched/sched_waking"))
        assertTrue(config.contains("atrace_apps: \"com.android.systemui\""))
        assertTrue(config.contains("name: \"android.surfaceflinger.frametimeline\""))
        assertTrue(config.contains("scan_all_processes_on_start: true"))
        assertEquals(20_000, PerfettoTraceCapture.DURATION_MS)
    }

    @Test
    fun onlyCompleteSavedReceiptCanBePresentedAsSaved() {
        val receipt = PerfettoTraceReceipt(
            TraceCaptureStatus.SAVED, 1_000_000_000L, 21_000_000_000L,
            "Guiyuan-Trace-fixture.perfetto-trace", 123_000L,
        )
        assertTrue(receipt.valid())
        assertFalse(receipt.copy(bytes = null).valid())
        assertFalse(receipt.copy(savedName = "../Guiyuan-Trace-fixture.perfetto-trace").valid())
        assertFalse(receipt.copy(commandEndedBootNs = 1L).valid())
        assertFalse(receipt.copy(status = TraceCaptureStatus.PROCESS_FAILED).valid())
        assertTrue(PerfettoTraceReceipt(TraceCaptureStatus.START_FAILED, null, null).valid())
    }

    @Test
    fun simpleBinaryAdmissionRejectsTextAndTruncationWithoutClaimingFullProtoValidation() {
        val file = File.createTempFile("guiyuan-trace-test-", ".perfetto-trace")
        try {
            file.writeBytes(byteArrayOf(0x0A, 0x02, 0x08, 0x01))
            assertFalse(PerfettoTraceCapture.validOutput(file))
            file.writeBytes(ByteArray(256) { if (it == 0) 0x0A else 0x01 })
            assertTrue(PerfettoTraceCapture.validOutput(file))
            file.writeText("perfetto: failed to attach to source")
            assertFalse(PerfettoTraceCapture.validOutput(file))
        } finally {
            file.delete()
        }
    }
}
