package com.chaners.guiyuan.system

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import com.chaners.guiyuan.BuildConfig
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
internal enum class TraceCaptureStatus {
    SAVED, START_FAILED, PROCESS_FAILED, TIMED_OUT, INVALID_OUTPUT, TOO_LARGE, SAVE_FAILED,
}

/** Exact run outcome, not proof that every requested Perfetto data source was active. */
@Serializable
internal data class PerfettoTraceReceipt(
    val status: TraceCaptureStatus,
    val commandStartedBootNs: Long?,
    val commandEndedBootNs: Long?,
    val savedName: String? = null,
    val bytes: Long? = null,
) {
    fun valid(): Boolean {
        if (commandStartedBootNs != null && commandStartedBootNs <= 0L) return false
        if (commandEndedBootNs != null && (commandStartedBootNs == null ||
                commandEndedBootNs < commandStartedBootNs)) return false
        return if (status == TraceCaptureStatus.SAVED) {
            savedName?.startsWith("Guiyuan-Trace-") == true &&
                savedName.endsWith(".perfetto-trace") &&
                '/' !in savedName && '\\' !in savedName &&
                bytes != null && bytes in 128L..(32L * 1024 * 1024)
        } else savedName == null && bytes == null
    }
}

/**
 * One opt-in, non-background capture. No shell arguments contain user-supplied input.
 * Raw traces may reveal system/app activity; export occurs only for the explicit trace scenario.
 */
internal object PerfettoTraceCapture {
    const val DURATION_MS = 20_000
    private const val WAIT_SECONDS = 28L
    private const val MAX_BYTES = 32L * 1024 * 1024
    private const val MIN_BYTES = 128L
    private const val BINARY_TRACE_FIRST_BYTE = 0x0A
    private const val FILE_PREFIX = "Guiyuan-Trace-"
    private const val MIME = "application/octet-stream"
    private const val COMMAND = "/system/bin/perfetto --txt -c - -o -"

    // Fixed pbtxt configuration: no arbitrary paths, processes or user-controlled shell snippets.
    internal val config = """
        duration_ms: $DURATION_MS
        buffers { size_kb: 8192 fill_policy: DISCARD }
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

    internal fun validOutput(file: File): Boolean =
        file.isFile && file.length() in MIN_BYTES..MAX_BYTES &&
            file.inputStream().use { it.read() == BINARY_TRACE_FIRST_BYTE }

    suspend fun capture(context: Context): PerfettoTraceReceipt = withContext(Dispatchers.IO) {
        var started: Long? = null
        var ended: Long? = null
        val raw = try {
            File.createTempFile("guiyuan-perfetto-", ".partial", context.cacheDir)
        } catch (_: IOException) {
            return@withContext PerfettoTraceReceipt(TraceCaptureStatus.START_FAILED, null, null)
        }
        val errors = try {
            File.createTempFile("guiyuan-perfetto-", ".stderr", context.cacheDir)
        } catch (_: IOException) {
            raw.delete()
            return@withContext PerfettoTraceReceipt(TraceCaptureStatus.START_FAILED, null, null)
        }
        var process: Process? = null
        try {
            started = SystemClock.elapsedRealtimeNanos()
            val active = try {
                ProcessBuilder("su", "-c", COMMAND)
                    .redirectOutput(raw)
                    .redirectError(errors)
                    .start()
            } catch (_: IOException) {
                return@withContext PerfettoTraceReceipt(TraceCaptureStatus.START_FAILED, started, SystemClock.elapsedRealtimeNanos())
            }
            process = active
            active.outputStream.bufferedWriter().use { writer -> writer.write(config) }
            val finished = runInterruptible(Dispatchers.IO) { active.waitFor(WAIT_SECONDS, TimeUnit.SECONDS) }
            ended = SystemClock.elapsedRealtimeNanos()
            if (!finished) return@withContext PerfettoTraceReceipt(TraceCaptureStatus.TIMED_OUT, started, ended)
            if (active.exitValue() != 0) return@withContext PerfettoTraceReceipt(TraceCaptureStatus.PROCESS_FAILED, started, ended)
            if (raw.length() > MAX_BYTES) return@withContext PerfettoTraceReceipt(TraceCaptureStatus.TOO_LARGE, started, ended)
            if (!validOutput(raw)) return@withContext PerfettoTraceReceipt(TraceCaptureStatus.INVALID_OUTPUT, started, ended)
            val name = "$FILE_PREFIX${BuildConfig.BUILD_ID}-${UUID.randomUUID()}.perfetto-trace"
            return@withContext if (runCatching { save(context, raw, name) }.getOrDefault(false)) {
                PerfettoTraceReceipt(TraceCaptureStatus.SAVED, started, ended, name, raw.length())
            } else PerfettoTraceReceipt(TraceCaptureStatus.SAVE_FAILED, started, ended)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: InterruptedException) {
            throw CancellationException("Perfetto capture interrupted").apply { initCause(error) }
        } catch (error: Exception) {
            PerfettoTraceReceipt(TraceCaptureStatus.PROCESS_FAILED, started, SystemClock.elapsedRealtimeNanos())
        } finally {
            process?.let { active ->
                if (active.isAlive) {
                    active.destroy()
                    if (active.isAlive) active.destroyForcibly()
                }
            }
            raw.delete()
            errors.delete()
        }
    }

    private fun save(context: Context, source: File, name: String): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, MIME)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Guiyuan/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val location = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(location, values) ?: return false
        var saved = false
        try {
            val output = resolver.openOutputStream(uri, "w") ?: return false
            output.use { writer ->
                source.inputStream().use { reader -> reader.copyTo(writer) }
            }
            val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            saved = resolver.update(uri, publish, null, null) > 0
            return saved
        } finally {
            if (!saved) runCatching { resolver.delete(uri, null, null) }
        }
    }
}
