package com.chaners.guiyuan.system

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** Only generated UUIDs can address a private, service-created trace or detached session. */
internal class PerfettoTraceOwner private constructor(val token: String) {
    val key: String get() = "guiyuan-$token"
    val path: String get() = "/data/misc/perfetto-traces/guiyuan-$token.partial"
    fun startCommand(duration: PerformanceDuration?): String =
        "[ ! -e '$path' ] || exit 73\nexec /system/bin/perfetto --txt -c - --detach=$key <<'GUIYUAN_CONFIG'\n" +
            PerfettoTraceCapture.config(this, duration) + "GUIYUAN_CONFIG\n"
    fun stopCommand(): String = "/system/bin/perfetto --attach=$key --stop"
    fun readCommand(): String = "/system/bin/toybox head -c ${PerfettoTraceCapture.MAX_BYTES + 1L} '$path'"
    fun removeCommand(): String = "/system/bin/rm -f -- '$path' && [ ! -e '$path' ]"

    companion object {
        private val UUID_PATTERN = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")
        fun create(): PerfettoTraceOwner = PerfettoTraceOwner(UUID.randomUUID().toString())
        fun parse(value: String): PerfettoTraceOwner? = value.takeIf { it.matches(UUID_PATTERN) }?.let(::PerfettoTraceOwner)
    }
}

/** Durable ownership of exactly one native temporary file, never a directory sweep. */
private class PerfettoOwnerJournal(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "performance-trace-owner"))

    fun read(): PerfettoTraceOwner? {
        val token = try {
            file.openRead().use { input ->
                val bytes = input.readNBytes(37)
                check(bytes.size == 36 && input.read() == -1) { "Invalid trace owner journal" }
                String(bytes, Charsets.UTF_8)
            }
        } catch (missing: FileNotFoundException) {
            if (file.baseFile.exists()) throw missing
            return null
        }
        return requireNotNull(PerfettoTraceOwner.parse(token))
    }

    fun claim(owner: PerfettoTraceOwner) {
        val stream = file.startWrite()
        try {
            stream.write(owner.token.toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (error: IOException) {
            file.failWrite(stream)
            throw error
        }
    }

    fun clear() = file.delete()
}

/** Explicit native detach/attach lifecycle; root staging is recovered only on another requested trace. */
internal object PerfettoNativeCapture {
    private const val COMMAND_TIMEOUT_SECONDS = 15L
    private const val READ_TIMEOUT_SECONDS = 20L
    private const val ERROR_BYTES = 512

    suspend fun capture(
        context: Context,
        stop: Deferred<Unit>,
        ready: CompletableDeferred<Boolean>,
        duration: PerformanceDuration?,
        retainStaged: (StagedPerfettoTrace) -> Unit,
    ): StagedPerfettoTrace {
        val journal = PerfettoOwnerJournal(context)
        val owner = PerfettoTraceOwner.create()
        var claimed = false
        var closed = false
        var retained = false
        var raw: File? = null
        var evidence = TraceCommandEvidence()

        fun failed(status: TraceCaptureStatus) = StagedPerfettoTrace(context, null, status, evidence)
        try {
            val preparationFailure = prepareCapture(context, journal)
            if (preparationFailure != null) {
                evidence = evidence.copy(stderrExcerpt = preparationFailure)
                return failed(TraceCaptureStatus.START_FAILED)
            }
            withContext(Dispatchers.IO) {
                raw = createStagedFile(context.cacheDir)
                journal.claim(owner)
                claimed = true
            }
            evidence = evidence.copy(startedBootNs = SystemClock.elapsedRealtimeNanos())
            val start = RootShell.execute(context, owner.startCommand(duration), COMMAND_TIMEOUT_SECONDS)
            evidence = commandEvidence(evidence, start)
            startFailure(start)?.let { return failed(it) }
            // The native detach acknowledgement is not proof that all producers started.
            ready.complete(true)
            stop.await()
            val result = RootShell.execute(context, owner.stopCommand(), COMMAND_TIMEOUT_SECONDS)
            val stopReason = nativeTraceStopReason(result)
            evidence = commandEvidence(evidence, result).copy(stopReason = stopReason)
            closed = stopReason != null
            if (!closed) {
                return failed(if (result.timedOut) TraceCaptureStatus.TIMED_OUT else TraceCaptureStatus.PROCESS_FAILED)
            }
            val source = requireNotNull(raw)
            val read = readback(context, owner, source)
            evidence = evidence.copy(readback = read.evidence)
            read.failure?.let { return failed(it) }
            currentCoroutineContext().ensureActive()
            val staged = StagedPerfettoTrace(context, source, null, evidence)
            // Transfer ownership before the cancellable caller resumes from native cleanup.
            retainStaged(staged)
            retained = true
            return staged
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return failed(TraceCaptureStatus.PROCESS_FAILED)
        } finally {
            try {
                withContext(NonCancellable) {
                    try {
                        if (claimed) retireClaim(context, journal, owner, closed)
                    } finally {
                        if (!retained) withContext(Dispatchers.IO) { raw?.delete() }
                    }
                }
            } finally {
                ready.complete(false)
            }
        }
    }

    private suspend fun retireClaim(
        context: Context, journal: PerfettoOwnerJournal, owner: PerfettoTraceOwner, closed: Boolean,
    ) {
        try {
            if (retire(context, owner, closed)) withContext(Dispatchers.IO) { journal.clear() }
        } catch (_: Exception) {
            // Keep the journal if cleanup cannot be confirmed.
        }
    }

    private suspend fun prepareCapture(context: Context, journal: PerfettoOwnerJournal): String? {
        val previous = withContext(Dispatchers.IO) { journal.read() }
        if (previous != null) {
            if (!retire(context, previous, false)) return "Previous trace cleanup failed"
            withContext(Dispatchers.IO) { journal.clear() }
        }
        // Allow space for native staging plus readback.
        return if (withContext(Dispatchers.IO) { context.cacheDir.usableSpace } < 2L * PerfettoTraceCapture.MAX_BYTES)
            "Insufficient trace staging space" else null
    }

    private fun createStagedFile(cacheDir: File): File {
        // Single session owner: recover only Guiyuan private files from earlier captures.
        cacheDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith(PerfettoTraceCapture.STAGED_PREFIX) &&
                (file.name.endsWith(".partial") || file.name.endsWith(".stderr"))) file.delete()
        }
        return File.createTempFile(PerfettoTraceCapture.STAGED_PREFIX, ".partial", cacheDir)
    }

    private fun startFailure(result: RootShell.Result): TraceCaptureStatus? = when {
        serviceError(result) -> TraceCaptureStatus.START_REJECTED
        result.timedOut -> TraceCaptureStatus.TIMED_OUT
        !result.isSuccess -> TraceCaptureStatus.START_FAILED
        else -> null
    }

    private fun serviceError(result: RootShell.Result): Boolean =
        result.output.contains("Service error:") ||
            PerfettoTraceCapture.invalidTraceStatus(result.output) == TraceCaptureStatus.START_REJECTED

    private suspend fun retire(context: Context, owner: PerfettoTraceOwner, closed: Boolean): Boolean {
        if (!closed && nativeTraceStopReason(RootShell.execute(context, owner.stopCommand(), COMMAND_TIMEOUT_SECONDS)) == null) return false
        return RootShell.execute(context, owner.removeCommand(), 5L).isSuccess
    }

    private fun commandEvidence(previous: TraceCommandEvidence, result: RootShell.Result): TraceCommandEvidence {
        val message = result.output.takeLast(ERROR_BYTES + 1).map { if (Character.isISOControl(it)) ' ' else it }.joinToString("").trim()
        return previous.copy(
            endedBootNs = SystemClock.elapsedRealtimeNanos(),
            exitCode = result.exitCode,
            stderrExcerpt = message.take(ERROR_BYTES).takeIf { it.isNotEmpty() },
            stderrTruncated = result.truncated || result.output.length > ERROR_BYTES,
        )
    }

    private data class Readback(val failure: TraceCaptureStatus?, val evidence: TraceReadbackEvidence)

    /** Read only after native completion, with a hard local byte cap even on unexpected output. */
    private suspend fun readback(context: Context, owner: PerfettoTraceOwner, raw: File): Readback =
        withContext(Dispatchers.IO) {
            val errors = File.createTempFile(PerfettoTraceCapture.STAGED_PREFIX, ".stderr", context.cacheDir)
            var process: Process? = null
            try {
                val active = ProcessBuilder("su", "-c", owner.readCommand())
                    .redirectOutput(raw).redirectError(errors).start()
                process = active
                val finished = runInterruptible { active.waitFor(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS) }
                if (!finished) stopReadbackProcess(active)
                val exitCode = if (finished) active.exitValue() else null
                val failure = when {
                    !finished -> TraceCaptureStatus.TIMED_OUT
                    exitCode != 0 -> TraceCaptureStatus.PROCESS_FAILED
                    raw.length() > PerfettoTraceCapture.MAX_BYTES -> TraceCaptureStatus.TOO_LARGE
                    !PerfettoTraceCapture.validOutput(raw) -> TraceCaptureStatus.INVALID_OUTPUT
                    else -> null
                }
                Readback(failure, readbackEvidence(errors, exitCode, !finished))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                Readback(TraceCaptureStatus.PROCESS_FAILED, readbackEvidence(errors, null, false, error.javaClass.simpleName))
            } catch (error: SecurityException) {
                Readback(TraceCaptureStatus.PROCESS_FAILED, readbackEvidence(errors, null, false, error.javaClass.simpleName))
            } finally {
                process?.let(::stopReadbackProcess)
                errors.delete()
            }
        }

    private fun stopReadbackProcess(process: Process) {
        if (!process.isAlive) return
        process.destroyForcibly()
        try {
            process.waitFor(1L, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun readbackEvidence(
        errors: File, exitCode: Int?, timedOut: Boolean, fallback: String? = null,
    ): TraceReadbackEvidence {
        val (message, truncated) = try {
            RandomAccessFile(errors, "r").use { reader ->
                val size = reader.length()
                val start = (size - ERROR_BYTES).coerceAtLeast(0L)
                reader.seek(start)
                val data = ByteArray((size - start).toInt())
                reader.readFully(data)
                val sanitized = data.toString(Charsets.UTF_8)
                    .map { if (Character.isISOControl(it)) ' ' else it }.joinToString("").trim()
                sanitized.takeIf { it.isNotEmpty() } to (start > 0L)
            }
        } catch (_: IOException) {
            null to false
        }
        return TraceReadbackEvidence(exitCode, timedOut, message ?: fallback, truncated)
    }

}

/** Perfetto CLI exit 2 is meaningful only with its own re-attach failure diagnostic. */
internal fun nativeTraceStopReason(result: RootShell.Result): TraceStopReason? {
    if (result.timedOut || result.error != null) return null
    if (result.exitCode == 2 && result.output.contains("Session re-attach failed")) {
        return TraceStopReason.ATTACH_UNAVAILABLE
    }
    if (!result.isSuccess || result.output.contains("Service error:") ||
        PerfettoTraceCapture.invalidTraceStatus(result.output) == TraceCaptureStatus.START_REJECTED) return null
    return if (result.output.contains("Final flush unsuccessful")) TraceStopReason.FLUSH_FAILED
        else TraceStopReason.SAMPLE_ENDED
}
