package com.chaners.guiyuan.system

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

internal object RootShell {
    private const val MAX_OUTPUT_BYTES = 2 * 1024 * 1024
    private const val OUTPUT_PREFIX = "guiyuan-root-"
    private const val OUTPUT_SUFFIX = ".log"

    // Only the first app-process use can retire previous-process output names.
    // Later commands may overlap, so no recurring sweep of active captures.
    private val recoveryLock = Any()
    @Volatile private var recovered = false

    private fun recoverOnce(cacheDir: File) {
        if (recovered) return
        synchronized(recoveryLock) {
            if (!recovered) {
                removeAbandonedRootOutputs(cacheDir)
                recovered = true
            }
        }
    }

    internal fun removeAbandonedRootOutputs(cacheDir: File) {
        cacheDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.startsWith(OUTPUT_PREFIX) &&
                old.name.endsWith(OUTPUT_SUFFIX)) old.delete()
        }
    }

    suspend fun execute(
        context: Context,
        command: String,
        timeoutSeconds: Long,
    ): Result =
        execute(
            builder = ProcessBuilder("su", "-c", command),
            timeoutSeconds = timeoutSeconds,
            cacheDir = context.cacheDir,
            recoverPreviousProcess = true,
        )

    @Suppress("TooGenericExceptionCaught")
    internal suspend fun execute(
        builder: ProcessBuilder,
        timeoutSeconds: Long,
        cacheDir: File,
        recoverPreviousProcess: Boolean = false,
    ): Result = withContext(Dispatchers.IO) {
        var process: Process? = null
        var capture: File? = null
        try {
            // A redirected file cannot be held open as a pipe by a shell descendant.
            if (recoverPreviousProcess) recoverOnce(cacheDir)
            val output = File.createTempFile(OUTPUT_PREFIX, OUTPUT_SUFFIX, cacheDir)
            capture = output
            val running =
                builder
                    .redirectErrorStream(true)
                    .redirectOutput(output)
                    .start()
            process = running

            val finished = runInterruptible(Dispatchers.IO) {
                running.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            }
            if (!finished) {
                running.destroy()
                if (!running.waitFor(1, TimeUnit.SECONDS)) {
                    running.destroyForcibly()
                }
                val captured = readOutput(output)
                Result(
                    exitCode = null,
                    output = captured.text,
                    timedOut = true,
                    error = null,
                    truncated = captured.truncated,
                )
            } else {
                val captured = readOutput(output)
                Result(
                    exitCode = running.exitValue(),
                    output = captured.text,
                    timedOut = false,
                    error = null,
                    truncated = captured.truncated,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result(
                exitCode = null,
                output = "",
                timedOut = false,
                error = error.javaClass.simpleName,
            )
        } finally {
            process?.let { running ->
                if (running.isAlive) {
                    running.destroyForcibly()
                    // destroyForcibly() is asynchronous: do not return a cancelled
                    // command until its direct process has actually exited.
                    try {
                        running.waitFor(1, TimeUnit.SECONDS)
                    } catch (interrupted: InterruptedException) {
                        Thread.currentThread().interrupt()
                    }
                }
            }
            capture?.delete()
        }
    }

    private data class Capture(val text: String, val truncated: Boolean)

    private fun readOutput(file: File): Capture =
        RandomAccessFile(file, "r").use { reader ->
            val size = reader.length()
            val start = (size - MAX_OUTPUT_BYTES).coerceAtLeast(0L)
            val truncated = start > 0L
            val startsOnLine =
                !truncated ||
                    run {
                        reader.seek(start - 1)
                        reader.read() == '\n'.code
                    }

            reader.seek(start)
            val bytes = ByteArray((size - start).toInt())
            reader.readFully(bytes)
            val text = bytes.toString(Charsets.UTF_8)

            Capture(
                text = if (startsOnLine) text else text.substringAfter('\n', ""),
                truncated = truncated,
            )
        }

    internal data class Result(
        val exitCode: Int?,
        val output: String,
        val timedOut: Boolean,
        val error: String?,
        val truncated: Boolean = false,
    ) {
        val isSuccess: Boolean
            get() = exitCode == 0 && !timedOut && error == null
    }
}
