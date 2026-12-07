package com.chaners.guiyuan.system

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.chaners.guiyuan.settings.OnboardingPrefs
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
    private val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val columns = arrayOf("_id", "_display_name", "date_added", "_size")
    private val owned = "relative_path=? AND owner_package_name=? AND is_pending=0 AND is_trashed=0"

    private fun ownedArgs(context: Context) = arrayOf("${PerfettoTraceCapture.outputDirectory}/", context.packageName)

    /** Publication and record-linked maintenance share one storage owner. */
    suspend fun <T> publication(block: suspend () -> T): T = mutex.withLock { block() }

    // Called inside publication; cleanup follows the committed history record.
    fun notePublished() {
        changes.value += 1L
    }

    private fun linkedNames(record: PerformanceResultSnapshot): Set<String> {
        val rounds = when (val state = record.state) {
            is PerformanceState.Finished -> state.rounds
            is PerformanceState.Interrupted -> state.rounds
            is PerformanceState.Cancelled -> state.rounds
            else -> emptyList()
        }
        return rounds.mapNotNull { round ->
            round.trace?.takeIf { it.status == TraceCaptureStatus.SAVED }?.savedName
                ?.takeIf(TraceRetentionPolicy::isManagedName)
        }.toSet()
    }

    /** Identify whole records to evict before removing their files. */
    suspend fun overBudgetRecordIds(context: Context, records: List<PerformanceResultSnapshot>): Set<String> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching { overBudget(context, records) }
                    .onFailure(::rethrowUserOperationFatal).getOrDefault(emptySet())
            }
        }

    /** Only delete an exact automatic MediaStore row after the history commit. */
    suspend fun pruneUnreferenced(context: Context, records: List<PerformanceResultSnapshot>) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching { prune(context, records) }.onFailure(::rethrowUserOperationFatal)
                changes.value += 1L
            }
        }

    private fun overBudget(context: Context, records: List<PerformanceResultSnapshot>): Set<String> {
        if (OnboardingPrefs.readingRequirements(context).privacy) return emptySet()
        val rows = query(context, null) ?: return emptySet()
        val references = records.map { TraceRetentionPolicy.Record(it.id, linkedNames(it)) }
        return TraceRetentionPolicy.overBudget(references, rows)
    }

    private fun prune(context: Context, records: List<PerformanceResultSnapshot>) {
        if (OnboardingPrefs.readingRequirements(context).privacy) return
        val rows = query(context, null) ?: return
        val names = records.flatMap(::linkedNames).toSet()
        TraceRetentionPolicy.unreferenced(rows, names).forEach { row ->
            runCatching { deleteOwnedRow(context, row) }.onFailure(::rethrowUserOperationFatal)
        }
    }

    private fun deleteOwnedRow(context: Context, row: TraceRetentionPolicy.Entry) {
        context.contentResolver.delete(
            ContentUris.withAppendedId(collection, row.id),
            "$owned AND _display_name=? AND date_added=? AND _size=?",
            ownedArgs(context) + arrayOf(row.name, row.addedSeconds.toString(), row.bytes.toString()),
        )
    }

    private fun query(context: Context, name: String?): List<TraceRetentionPolicy.Entry>? {
        val selection = if (name == null) "$owned AND _display_name LIKE ?" else "$owned AND _display_name=?"
        val args = ownedArgs(context) + (name ?: "Guiyuan-Trace-%")
        return context.contentResolver.query(collection, columns, selection, args, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(TraceRetentionPolicy.Entry(
                    cursor.getLong(0), cursor.getString(1) ?: "", cursor.getLong(2), cursor.getLong(3),
                ))
            }
        }
    }

    private fun matchingUri(context: Context, name: String, bytes: Long): Uri? {
        val rows = query(context, name) ?: error("Trace query unavailable")
        if (rows.isEmpty()) return null
        val row = rows.single()
        if (row.bytes != bytes) error("Trace metadata changed")
        return ContentUris.withAppendedId(collection, row.id)
    }

    suspend fun status(context: Context, name: String, bytes: Long): TraceFileStatus = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                inspectTraceFile(context, matchingUri(context, name, bytes), bytes)
            }.onFailure(::rethrowUserOperationFatal).getOrDefault(TraceFileStatus.UNVERIFIED)
        }
    }

    /** Explicit SAF copy, never admitted to the automatic cleanup namespace. */
    suspend fun export(context: Context, name: String, bytes: Long, destination: Uri): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching {
                    exportTrace(context, matchingUri(context, name, bytes), destination, bytes)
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
        val output = resolver.openOutputStream(destination, "w") ?: error("Trace destination unavailable")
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
