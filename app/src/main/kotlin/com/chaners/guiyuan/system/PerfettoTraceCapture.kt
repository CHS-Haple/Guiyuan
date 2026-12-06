package com.chaners.guiyuan.system

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
internal enum class TraceCaptureStatus {
    SAVED, START_FAILED, PROCESS_FAILED, TIMED_OUT, INVALID_OUTPUT, TOO_LARGE, SAVE_FAILED,
    START_REJECTED,
}

@Serializable
internal enum class TraceStopReason { SAMPLE_ENDED, NATIVE_ENDED, ATTACH_UNAVAILABLE, FLUSH_FAILED }

@Serializable
internal data class TraceReadbackEvidence(
    val exitCode: Int?,
    val timedOut: Boolean,
    val stderrExcerpt: String? = null,
    val stderrTruncated: Boolean = false,
) {
    fun valid(): Boolean = (exitCode == null || exitCode >= 0) &&
        (!timedOut || exitCode == null) &&
        (stderrExcerpt == null || (stderrExcerpt.length <= 512 && stderrExcerpt.none { Character.isISOControl(it) }))
}

/** The trace and its producer availability have not been verified by Trace Processor. */
@Serializable
internal data class PerfettoTraceReceipt(
    val status: TraceCaptureStatus,
    val commandStartedBootNs: Long?,
    val commandEndedBootNs: Long?,
    val savedName: String? = null,
    val bytes: Long? = null,
    val exitCode: Int? = null,
    val stderrExcerpt: String? = null,
    val stderrTruncated: Boolean = false,
    val sha256: String? = null,
    val inspection: PerfettoTraceInspection? = null,
    val stopReason: TraceStopReason? = null,
    val readback: TraceReadbackEvidence? = null,
) {
    fun valid(): Boolean {
        if (exitCode != null && exitCode < 0) return false
        if (sha256 != null && (sha256.length != 64 ||
                sha256.any { it !in '0'..'9' && it !in 'a'..'f' })) return false
        if (status != TraceCaptureStatus.SAVED && (sha256 != null || inspection != null)) return false
        if (inspection != null && !inspection.valid()) return false
        if (readback != null && !readback.valid()) return false
        if (status == TraceCaptureStatus.SAVED && readback != null && (readback.exitCode != 0 || readback.timedOut)) return false
        if (stderrExcerpt != null && (stderrExcerpt.length > 512 ||
                stderrExcerpt.any { Character.isISOControl(it) })) return false
        if (commandStartedBootNs != null && commandStartedBootNs <= 0L) return false
        if (commandEndedBootNs != null && (commandStartedBootNs == null ||
                commandEndedBootNs < commandStartedBootNs)) return false
        return if (status == TraceCaptureStatus.SAVED) {
            commandStartedBootNs != null && commandEndedBootNs != null &&
                savedName?.startsWith("Guiyuan-Trace-") == true &&
                savedName.endsWith(".perfetto-trace") &&
                '/' !in savedName && '\\' !in savedName &&
                bytes != null && bytes in 128L..PerfettoTraceCapture.MAX_BYTES
        } else savedName == null && bytes == null
    }
}

internal data class TraceCommandEvidence(
    val startedBootNs: Long? = null,
    val endedBootNs: Long? = null,
    val exitCode: Int? = null,
    val stderrExcerpt: String? = null,
    val stderrTruncated: Boolean = false,
    val stopReason: TraceStopReason? = null,
    val readback: TraceReadbackEvidence? = null,
)

/**
 * App-private staged file. Only a completed, accepted round may publish it
 * to shared Downloads. Discard on cancellation, interruption or lost ownership.
 */
internal class StagedPerfettoTrace(
    private val context: Context,
    private val source: File?,
    private val failure: TraceCaptureStatus?,
    private val command: TraceCommandEvidence,
) {
    private fun receipt(
        status: TraceCaptureStatus, name: String? = null, bytes: Long? = null, sha256: String? = null,
        inspection: PerfettoTraceInspection? = null,
    ) = PerfettoTraceReceipt(
        status, command.startedBootNs, command.endedBootNs, name, bytes,
        command.exitCode, command.stderrExcerpt, command.stderrTruncated, sha256, inspection, command.stopReason, command.readback,
    )

    suspend fun publish(): PerfettoTraceReceipt {
        if (source == null) return receipt(failure ?: TraceCaptureStatus.INVALID_OUTPUT)
        var published: PerfettoTraceCapture.SavedTrace? = null
        var handedOff = false
        try {
            val result = withContext(Dispatchers.IO) {
                try {
                    currentCoroutineContext().ensureActive()
                    if (!PerfettoTraceCapture.validOutput(source)) {
                        receipt(TraceCaptureStatus.INVALID_OUTPUT)
                    } else {
                        val name = PerfettoTraceCapture.fileName()
                        val bytes = source.length()
                        val inspection = runInterruptible(Dispatchers.IO) {
                            PerfettoTraceInspector.inspect(source)
                        }
                        val saved = PerfettoTraceCapture.save(context, source, name)
                        published = saved
                        if (saved != null) receipt(TraceCaptureStatus.SAVED, name, bytes, saved.sha256, inspection)
                        else receipt(TraceCaptureStatus.SAVE_FAILED)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    receipt(TraceCaptureStatus.SAVE_FAILED)
                } finally {
                    source.delete()
                }
            }
            handedOff = result.status == TraceCaptureStatus.SAVED
            return result
        } finally {
            // A published MediaStore row still belongs to this operation until
            // the result returns successfully from the IO dispatcher.
            if (!handedOff) published?.let { saved ->
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { context.contentResolver.delete(saved.uri, null, null) }
                        .onFailure(::rethrowUserOperationFatal)
                }
            }
        }
    }

    fun discard() { source?.delete() }
}

/**
 * Bounded trace configuration and app-private admission/publication.
 * The raw system trace may include sensitive activity; never auto-upload.
 */
internal object PerfettoTraceCapture {
    // Historical 20-second trace protocol; new traces follow the selected sample.
    const val DURATION_MS = 20_000
    const val MANUAL_TRACE_LIMIT_MS = 600_000L
    internal fun nativeLimitMs(duration: PerformanceDuration?): Long =
        duration?.let { it.seconds * 1_000L + 20_000L } ?: MANUAL_TRACE_LIMIT_MS
    internal const val MAX_BYTES = 256L * 1024 * 1024
    private const val MIN_BYTES = 128L
    private const val FILE_PREFIX = "Guiyuan-Trace-"
    internal const val STAGED_PREFIX = "guiyuan-perfetto-"
    private const val MIME = "application/octet-stream"

    /** Actual external-primary relative path; directory names must not be translated. */
    internal val outputDirectory: String get() = "${Environment.DIRECTORY_DOWNLOADS}/Guiyuan"

    // Direct service-owned output_path avoids passing an app-cache FD across SELinux.
    // Separate high-rate scheduling data from FrameTimeline and process metadata.
    internal fun config(owner: PerfettoTraceOwner, duration: PerformanceDuration?): String = """
        duration_ms: ${nativeLimitMs(duration)}
        prefer_suspend_clock_for_duration: true
        write_into_file: true
        output_path: "${owner.path}"
        file_write_period_ms: 1000
        max_file_size_bytes: $MAX_BYTES
        buffers { size_kb: 16384 fill_policy: RING_BUFFER }
        buffers { size_kb: 8192 fill_policy: RING_BUFFER }
        buffers { size_kb: 4096 fill_policy: RING_BUFFER }
        data_sources {
          config {
            name: "linux.ftrace"
            target_buffer: 0
            ftrace_config {
              compact_sched { enabled: true }
              ftrace_events: "sched/sched_switch"
              ftrace_events: "sched/sched_waking"
              ftrace_events: "power/cpu_frequency"
              atrace_categories: "gfx"
              atrace_categories: "view"
              atrace_categories: "input"
              atrace_apps: "com.android.systemui"
            }
          }
        }
        data_sources { config { name: "linux.process_stats" target_buffer: 2
          process_stats_config { scan_all_processes_on_start: true } } }
        data_sources { config { name: "android.surfaceflinger.frametimeline" target_buffer: 1 } }
    """.trimIndent() + "\n"

    internal fun fileName() = GeneratedFileNames.create(FILE_PREFIX, ".perfetto-trace", unique = true)

    /**
     * Only checks the outer repeated Trace.packet field: tag 0x0A, bounded
     * protobuf varint length, exact EOF. This does not verify packet bodies,
     * producer availability, frames, or completeness of a valid trace.
     */
    internal fun validOutput(file: File): Boolean {
        val bytes = file.length()
        if (!file.isFile || bytes !in MIN_BYTES..MAX_BYTES) return false
        return try {
            file.inputStream().buffered().use { input -> validPackets(input, bytes) }
        } catch (_: IOException) {
            false
        }
    }

    private fun validPackets(input: InputStream, bytes: Long): Boolean {
        var remaining = bytes
        while (remaining > 0L) {
            val consumed = skipOuterPacket(input, remaining)
            if (consumed <= 0L) return false
            remaining -= consumed
        }
        return true
    }

    /** Validate packet framing, not packet contents or producer availability. */
    private fun skipOuterPacket(input: InputStream, remaining: Long): Long {
        if (remaining < 3L || input.read() != 0x0A) return -1L
        var headerBytes = 1L
        var length = 0L
        var terminated = false
        for (index in 0..4) {
            if (headerBytes >= remaining) return -1L
            val byte = input.read()
            if (byte < 0) return -1L
            headerBytes++
            length = length or ((byte and 0x7F).toLong() shl (index * 7))
            if ((byte and 0x80) == 0) {
                terminated = true
                break
            }
        }
        if (!terminated || length <= 0L || length > remaining - headerBytes) return -1L
        if (!skipPacketBody(input, length)) return -1L
        return headerBytes + length
    }

    private fun skipPacketBody(input: InputStream, length: Long): Boolean {
        var skipped = 0L
        while (skipped < length) {
            val step = input.skip(length - skipped)
            if (step > 0L) skipped += step
            else if (input.read() == -1) return false
            else skipped++
        }
        return true
    }

    /** A zero CLI exit code is not proof that EnableTracing succeeded. */
    internal fun invalidTraceStatus(stderr: String?): TraceCaptureStatus =
        if (stderr?.contains("EnableTracing IPC request rejected") == true) {
            TraceCaptureStatus.START_REJECTED
        } else {
            TraceCaptureStatus.INVALID_OUTPUT
        }

    /** Publish with rollback if cancellation or a file error occurs mid-copy. */
    internal data class SavedTrace(val uri: Uri, val sha256: String)

    internal suspend fun save(context: Context, source: File, name: String): SavedTrace? =
        TraceFiles.publication { publishOwned(context, source, name) }

    private suspend fun publishOwned(context: Context, source: File, name: String): SavedTrace? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, MIME)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$outputDirectory/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        currentCoroutineContext().ensureActive()
        val uri = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: return null
        var saved = false
        try {
            val output = resolver.openOutputStream(uri, "w") ?: return null
            val hash = output.use { copyWithHash(source, it) }
            currentCoroutineContext().ensureActive()
            val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            if (resolver.update(uri, publish, null, null) <= 0) return null
            // Cancellation during the publish call must still remove the file.
            currentCoroutineContext().ensureActive()
            TraceFiles.pruneOwned(context, uri)
            currentCoroutineContext().ensureActive()
            saved = true
            return SavedTrace(uri, hash)
        } finally {
            if (!saved) runCatching { resolver.delete(uri, null, null) }
        }
    }

    private suspend fun copyWithHash(source: File, output: OutputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        source.inputStream().use { reader ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = reader.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

}
