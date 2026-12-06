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

    /** Run only at explicit app startup or successful publication, not during sampling. */
    suspend fun maintain(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock { pruneOwned(context, null) }
    }

    /** Serialize the publication transaction with startup cleanup and user copies. */
    suspend fun <T> publication(block: suspend () -> T): T = mutex.withLock { block() }

    // Caller owns the publication mutex. Failed cleanup never rejects a saved trace.
    fun pruneOwned(context: Context, current: Uri?) {
        runCatching {
            if (OnboardingPrefs.readingRequirements(context).privacy) return
            val rows = query(context, null) ?: return
            val expired = TraceRetentionPolicy.expired(rows, System.currentTimeMillis() / 1000L,
                current?.let(ContentUris::parseId))
            val resolver = context.contentResolver
            expired.forEach { row ->
                // Recheck the selected row's ownership, location, name and metadata at deletion.
                runCatching {
                    resolver.delete(ContentUris.withAppendedId(collection, row.id),
                        "$owned AND _display_name=? AND date_added=? AND _size=?",
                        ownedArgs(context) + arrayOf(row.name, row.addedSeconds.toString(), row.bytes.toString()))
                }.onFailure(::rethrowUserOperationFatal)
            }
        }.onFailure(::rethrowUserOperationFatal)
        changes.value += 1L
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
                val uri = matchingUri(context, name, bytes) ?: return@withLock TraceFileStatus.MISSING
                context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                    if (descriptor.statSize == bytes) TraceFileStatus.PRESENT else TraceFileStatus.UNVERIFIED
                } ?: TraceFileStatus.UNVERIFIED
            }.onFailure(::rethrowUserOperationFatal).getOrDefault(TraceFileStatus.UNVERIFIED)
        }
    }

    /** Explicit SAF copy, never admitted to the automatic cleanup namespace. */
    suspend fun export(context: Context, name: String, bytes: Long, destination: Uri): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching {
                    require(destination.scheme == "content")
                    val resolver = context.contentResolver
                    val source = matchingUri(context, name, bytes) ?: return@withLock false
                    val outputName = resolver.query(destination, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    require(!outputName.isNullOrBlank() && !TraceRetentionPolicy.isManagedName(outputName))
                    require(source != destination)
                    val input = resolver.openInputStream(source) ?: error("Trace source unavailable")
                    input.use { reader ->
                        val output = resolver.openOutputStream(destination, "w") ?: error("Trace destination unavailable")
                        output.use { writer ->
                            val buffer = ByteArray(32 * 1024)
                            var copied = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = reader.read(buffer)
                                if (n < 0) break
                                require(n.toLong() <= bytes - copied)
                                writer.write(buffer, 0, n)
                                copied += n
                            }
                            check(copied == bytes)
                        }
                    }
                }.onFailure(::rethrowUserOperationFatal).isSuccess
            }
        }
}
