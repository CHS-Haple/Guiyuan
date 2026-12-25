package com.chaners.guiyuan.system

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class TraceFileStatus { PRESENT, MISSING, UNVERIFIED }

/** The MediaStore row and exact automatic namespace establish cleanup eligibility. */
internal object TraceFiles {
    private val mutex = Mutex()
    private val changes = MutableStateFlow(0L)
    val revision = changes.asStateFlow()
    /** Publication and record-linked maintenance share one storage owner. */
    suspend fun <T> publication(block: suspend () -> T): T = mutex.withLock { block() }

    // Called inside publication; cleanup follows the committed history record.
    fun notePublished() {
        changes.value += 1L
    }

    /** Identify whole records to evict before removing their files. */
    suspend fun overBudgetRecordIds(context: Context, records: List<PerformanceResultSnapshot>): Set<String> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching { overBudgetTraceRecords(context, records) }
                    .onFailure(::rethrowUserOperationFatal).getOrDefault(emptySet())
            }
        }

    /** Only delete an exact automatic MediaStore row after the history commit. */
    suspend fun pruneUnreferenced(context: Context, records: List<PerformanceResultSnapshot>) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching { pruneUnreferencedTraces(context, records) }.onFailure(::rethrowUserOperationFatal)
                changes.value += 1L
            }
        }

    suspend fun status(context: Context, name: String, bytes: Long): TraceFileStatus = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                inspectTraceFile(context, matchingTraceUri(context, name, bytes), bytes)
            }.onFailure(::rethrowUserOperationFatal).getOrDefault(TraceFileStatus.UNVERIFIED)
        }
    }

    /** Explicit SAF copy, never admitted to the automatic cleanup namespace. */
    suspend fun export(context: Context, name: String, bytes: Long, destination: Uri): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching {
                    exportTrace(context, matchingTraceUri(context, name, bytes), destination, bytes)
                }.onFailure(::rethrowUserOperationFatal).getOrDefault(false)
            }
        }
}

private fun inspectTraceFile(context: Context, uri: Uri?, bytes: Long): TraceFileStatus {
    if (uri == null) return TraceFileStatus.MISSING
    val size = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
    return if (size == bytes) TraceFileStatus.PRESENT else TraceFileStatus.UNVERIFIED
}

private suspend fun exportTrace(context: Context, source: Uri?, destination: Uri, bytes: Long): Boolean {
    if (source == null) return false
    require(destination.scheme == "content" && source != destination)
    val resolver = context.contentResolver
    val outputName = resolver.query(destination, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
    require(!outputName.isNullOrBlank() && !TraceRetentionPolicy.isManagedName(outputName))
    val input = resolver.openInputStream(source) ?: error("Trace source unavailable")
    input.use { reader ->
        val output = resolver.openOutputStream(destination, "wt") ?: error("Trace destination unavailable")
        output.use { writer ->
            copyTraceBytes(reader, writer, bytes)
        }
    }
    return true
}

private suspend fun copyTraceBytes(reader: java.io.InputStream, writer: java.io.OutputStream, bytes: Long) {
    val buffer = ByteArray(32 * 1024)
    var copied = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = reader.read(buffer)
        if (count < 0) break
        require(count.toLong() <= bytes - copied)
        writer.write(buffer, 0, count)
        copied += count
    }
    check(copied == bytes)
}
