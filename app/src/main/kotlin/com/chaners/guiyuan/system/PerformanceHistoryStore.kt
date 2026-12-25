package com.chaners.guiyuan.system

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal data class PerformanceHistoryState(
    val records: List<PerformanceResultSnapshot> = emptyList(),
    val loaded: Boolean = false,
    val failed: Boolean = false,
)

@Serializable
private data class PerformanceHistoryDocument(
    val schemaVersion: Int,
    val records: List<PerformanceResultSnapshot>,
)

/**
 * Single app-process owner. Read and replace the private snapshot only outside
 * the measured window; failed reads never authorize overwriting existing data.
 */
internal class PerformanceHistoryStore(private val file: File? = null) {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(PerformanceHistoryState(loaded = file == null))
    val state = mutableState.asStateFlow()

    suspend fun load() = mutex.withLock { loadLocked() }

    suspend fun append(record: PerformanceResultSnapshot): Boolean = mutex.withLock {
        if (loadLocked() && PerformanceReport.canExport(record.state)) {
            val candidates = (listOf(record) + state.value.records.filterNot { it.id == record.id }).take(MAX_RECORDS)
            replaceLocked(candidates, trimOldest = true)
        } else false
    }

    suspend fun remove(ids: Set<String>): Boolean = mutex.withLock {
        if (loadLocked()) replaceLocked(state.value.records.filterNot { it.id in ids }) else false
    }

    suspend fun clear(): Boolean = mutex.withLock {
        if (loadLocked()) replaceLocked(emptyList()) else false
    }

    private suspend fun loadLocked(): Boolean {
        if (state.value.loaded) return true
        val records = storageOperation {
            val source = requireNotNull(file)
            if (!source.exists()) emptyList()
            else {
                check(source.length() <= MAX_BYTES) { "History size exceeds limit" }
                val document = JsonCodec.decodeFromString<PerformanceHistoryDocument>(source.readText())
                check(document.schemaVersion == SCHEMA_VERSION) { "Unsupported history schema" }
                check(document.records.size <= MAX_RECORDS &&
                    document.records.map { it.id }.distinct().size == document.records.size &&
                    document.records.all { PerformanceReport.canExport(it.state) }) { "Invalid history records" }
                document.records
            }
        }
        mutableState.value = if (records == null) PerformanceHistoryState(failed = true)
        else {
            storageOperation {
                val source = requireNotNull(file)
                File(source.parentFile, "${source.name}.tmp").delete()
            }
            PerformanceHistoryState(records, loaded = true)
        }
        return records != null
    }

    private suspend fun replaceLocked(
        records: List<PerformanceResultSnapshot>,
        trimOldest: Boolean = false,
    ): Boolean {
        val target = file
        val committed = if (target == null) records else storageOperation {
            val retained = if (trimOldest) fitHistory(records) else records
            val bytes = encodeHistory(retained)
            check(bytes.size <= MAX_BYTES) { "History size exceeds limit" }
            val temporary = File(target.parentFile, "${target.name}.tmp")
            try {
                FileOutputStream(temporary).use { stream ->
                    stream.write(bytes)
                    stream.fd.sync()
                }
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                temporary.delete()
            }
            retained
        }
        mutableState.value = if (committed != null) PerformanceHistoryState(committed, loaded = true)
        else state.value.copy(failed = true)
        return committed != null
    }

    private fun encodeHistory(records: List<PerformanceResultSnapshot>): ByteArray =
        JsonCodec.encodeToString(PerformanceHistoryDocument(SCHEMA_VERSION, records)).encodeToByteArray()

    /** Keep the newest record or fail without evicting anything if it alone is too large. */
    private fun fitHistory(records: List<PerformanceResultSnapshot>): List<PerformanceResultSnapshot> {
        if (encodeHistory(records).size <= MAX_BYTES) return records
        check(records.isNotEmpty() && encodeHistory(records.take(1)).size <= MAX_BYTES) {
            "Newest history record exceeds limit"
        }
        var low = 1
        var high = records.size - 1
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (encodeHistory(records.take(middle)).size <= MAX_BYTES) low = middle
            else high = middle - 1
        }
        return records.take(low)
    }

    private suspend fun <T> storageOperation(block: () -> T): T? = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalStateException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    companion object {
        const val MAX_RECORDS = 100
        private const val SCHEMA_VERSION = 1
        private const val MAX_BYTES = 4 * 1024 * 1024
        private val JsonCodec = Json { encodeDefaults = true }
    }
}
