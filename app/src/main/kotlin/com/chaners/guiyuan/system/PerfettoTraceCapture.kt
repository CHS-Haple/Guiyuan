package com.chaners.guiyuan.system

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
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
) {
    fun valid(): Boolean {
        if (exitCode != null && exitCode < 0) return false
        if (sha256 != null && (sha256.length != 64 ||
                sha256.any { it !in '0'..'9' && it !in 'a'..'f' })) return false
        if (status != TraceCaptureStatus.SAVED && (sha256 != null || inspection != null)) return false
        if (inspection != null && !inspection.valid()) return false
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
        command.exitCode, command.stderrExcerpt, command.stderrTruncated, sha256, inspection,
    )

    suspend fun publish(): PerfettoTraceReceipt {
        if (source == null) return receipt(failure ?: TraceCaptureStatus.INVALID_OUTPUT)
        return withContext(Dispatchers.IO) {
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
                    val hash = PerfettoTraceCapture.save(context, source, name)
                    if (hash != null) receipt(TraceCaptureStatus.SAVED, name, bytes, hash, inspection)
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
    }

    fun discard() { source?.delete() }
}

/**
 * One explicit bounded capture, no service, polling, new Hook or user shell arguments.
 * The raw system trace may include sensitive activity; never auto-upload.
 */
internal object PerfettoTraceCapture {
    const val DURATION_MS = 20_000
    private const val WAIT_SECONDS = 28L
    internal const val MAX_BYTES = 64L * 1024 * 1024
    private const val MIN_BYTES = 128L
    private const val FILE_PREFIX = "Guiyuan-Trace-"
    private const val STAGED_PREFIX = "guiyuan-perfetto-"
    private const val MIME = "application/octet-stream"
    private const val ERROR_BYTES = 512
    private const val COMMAND = "/system/bin/perfetto --txt -c - -o -"

    /** Actual external-primary relative path; directory names must not be translated. */
    internal val outputDirectory: String get() = "${Environment.DIRECTORY_DOWNLOADS}/Guiyuan"

    // B2052 rejected tracing startup after the FD-based transport change.
    // Retain the previously working CLI readback; verify coverage in new device evidence.
    // Keep commentary OUT of pbtxt so native text-config parsing is unaffected.
    internal val config = """
        duration_ms: $DURATION_MS
        buffers { size_kb: 32768 fill_policy: DISCARD }
        data_sources {
          config {
            name: "linux.ftrace"
            ftrace_config {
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
        data_sources { config { name: "linux.process_stats"
          process_stats_config { scan_all_processes_on_start: true } } }
        data_sources { config { name: "android.surfaceflinger.frametimeline" } }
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
            file.inputStream().buffered().use { input ->
                var remaining = bytes
                var packets = 0
                while (remaining > 0L) {
                    val consumed = skipOuterPacket(input, remaining)
                    if (consumed <= 0L) return false
                    remaining -= consumed
                    packets++
                }
                packets > 0
            }
        } catch (_: IOException) {
            false
        }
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

    /** Preserve bounded own-command stderr so root/SELinux/CLI failures can be diagnosed. */
    private fun readStderr(errors: File): Pair<String?, Boolean> = try {
        val chunk = ByteArray(ERROR_BYTES)
        val count = errors.inputStream().use { it.read(chunk) }
        val text = if (count <= 0) null else String(chunk, 0, count, Charsets.UTF_8)
            .map { if (Character.isISOControl(it)) ' ' else it }.joinToString("")
            .trim().takeIf { it.isNotEmpty() }
        text to (errors.length() > ERROR_BYTES)
    } catch (_: IOException) {
        null to false
    }

    private fun purgeStale(context: Context) {
        context.cacheDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.startsWith(STAGED_PREFIX) &&
                (old.name.endsWith(".partial") || old.name.endsWith(".stderr"))) {
                old.delete()
            }
        }
    }

    suspend fun capture(context: Context): StagedPerfettoTrace {
        var staged: StagedPerfettoTrace? = null
        var handedOff = false
        try {
            val result = withContext(Dispatchers.IO) {
                capturePrivate(context).also { staged = it }
            }
            handedOff = true
            return result
        } finally {
            if (!handedOff) withContext(NonCancellable + Dispatchers.IO) { staged?.discard() }
        }
    }

    private suspend fun capturePrivate(context: Context): StagedPerfettoTrace {
        purgeStale(context)
        val raw = try {
            File.createTempFile(STAGED_PREFIX, ".partial", context.cacheDir)
        } catch (_: IOException) {
            null
        }
        return if (raw == null) {
            StagedPerfettoTrace(context, null, TraceCaptureStatus.START_FAILED, TraceCommandEvidence())
        } else {
            val errors = try {
                File.createTempFile(STAGED_PREFIX, ".stderr", context.cacheDir)
            } catch (_: IOException) {
                null
            }
            if (errors == null) {
                raw.delete()
                StagedPerfettoTrace(context, null, TraceCaptureStatus.START_FAILED, TraceCommandEvidence())
            } else {
                captureWithFiles(context, raw, errors)
            }
        }
    }

    /** One owner for process cancellation and temporary-file cleanup. */
    private suspend fun captureWithFiles(context: Context, raw: File, errors: File): StagedPerfettoTrace {
        var started: Long? = null
        var ended: Long? = null
        var process: Process? = null
        var retained = false

        fun staged(status: TraceCaptureStatus?, source: File?): StagedPerfettoTrace {
            val exit = process?.takeIf { !it.isAlive }?.let {
                runCatching { it.exitValue() }.getOrNull()
            }
            val (message, truncated) = readStderr(errors)
            return StagedPerfettoTrace(
                context, source, status,
                TraceCommandEvidence(started, ended ?: SystemClock.elapsedRealtimeNanos(),
                    exit, message, truncated),
            )
        }

        return try {
            started = SystemClock.elapsedRealtimeNanos()
            val active = try {
                ProcessBuilder("su", "-c", COMMAND)
                    .redirectOutput(raw)
                    .redirectError(errors)
                    .start()
            } catch (_: IOException) {
                null
            }
            if (active == null) {
                staged(TraceCaptureStatus.START_FAILED, null)
            } else {
                process = active
                active.outputStream.bufferedWriter().use { writer -> writer.write(config) }
                val finished = runInterruptible(Dispatchers.IO) {
                    active.waitFor(WAIT_SECONDS, TimeUnit.SECONDS)
                }
                ended = SystemClock.elapsedRealtimeNanos()
                val failure = traceFailure(finished, active, raw, errors)
                if (failure != null) {
                    staged(failure, null)
                } else {
                    currentCoroutineContext().ensureActive()
                    val captured = staged(null, raw)
                    retained = true
                    captured
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: InterruptedException) {
            throw CancellationException("Perfetto capture interrupted").apply { initCause(error) }
        } catch (_: Exception) {
            staged(TraceCaptureStatus.PROCESS_FAILED, null)
        } finally {
            process?.let { active ->
                if (active.isAlive) {
                    active.destroy()
                    if (active.isAlive) active.destroyForcibly()
                }
            }
            if (!retained) raw.delete()
            errors.delete()
        }
    }

    private fun traceFailure(
        finished: Boolean, process: Process, raw: File, errors: File,
    ): TraceCaptureStatus? = when {
        !finished -> TraceCaptureStatus.TIMED_OUT
        invalidTraceStatus(readStderr(errors).first) == TraceCaptureStatus.START_REJECTED ->
            TraceCaptureStatus.START_REJECTED
        process.exitValue() != 0 -> TraceCaptureStatus.PROCESS_FAILED
        raw.length() > MAX_BYTES -> TraceCaptureStatus.TOO_LARGE
        !validOutput(raw) -> TraceCaptureStatus.INVALID_OUTPUT
        else -> null
    }

    /** A zero CLI exit code is not proof that EnableTracing succeeded. */
    internal fun invalidTraceStatus(stderr: String?): TraceCaptureStatus =
        if (stderr?.contains("EnableTracing IPC request rejected") == true) {
            TraceCaptureStatus.START_REJECTED
        } else {
            TraceCaptureStatus.INVALID_OUTPUT
        }

    /** Publish with rollback if cancellation or a file error occurs mid-copy. */
    internal suspend fun save(context: Context, source: File, name: String): String? {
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
            saved = true
            return hash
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
