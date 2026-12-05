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
        if (!loadLocked()) return@withLock false
        if (!PerformanceReport.canExport(record.state)) return@withLock false
        replaceLocked((listOf(record) + state.value.records.filterNot { it.id == record.id }).take(MAX_RECORDS))
    }

    suspend fun remove(ids: Set<String>): Boolean = mutex.withLock {
        if (!loadLocked()) return@withLock false
        replaceLocked(state.value.records.filterNot { it.id in ids })
    }

    suspend fun clear(): Boolean = mutex.withLock {
        if (!loadLocked()) return@withLock false
        replaceLocked(emptyList())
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
        else PerformanceHistoryState(records, loaded = true)
        return records != null
    }

    private suspend fun replaceLocked(records: List<PerformanceResultSnapshot>): Boolean {
        val target = file
        val written = if (target == null) true else storageOperation {
            val bytes = JsonCodec.encodeToString(PerformanceHistoryDocument(SCHEMA_VERSION, records)).encodeToByteArray()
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
            true
        } == true
        mutableState.value = if (written) PerformanceHistoryState(records, loaded = true)
        else state.value.copy(failed = true)
        return written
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
