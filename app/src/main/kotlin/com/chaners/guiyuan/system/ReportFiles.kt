package com.chaners.guiyuan.system

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.chaners.guiyuan.BuildConfig
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class ReportKind(val prefix: String, val sharePrefix: String) {
    DIAGNOSTIC("Guiyuan-Diagnostic-", "Guiyuan-Share-Diagnostic-"),
    PERFORMANCE("Guiyuan-Performance-", "Guiyuan-Share-Performance-"),
}

/** Shared explicit export/share ownership; each report kind prunes only its own files. */
internal object ReportFiles {
    const val MIME_TYPE = "text/plain"

    private val publicationMutex = Mutex()
    private const val MAX_FILES = 3
    private val MAX_AGE_MS = TimeUnit.HOURS.toMillis(24)
    private val SHARE_PATH = "${Environment.DIRECTORY_DOWNLOADS}/Guiyuan/"
    private val COLLECTION =
        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    fun fileName(kind: ReportKind, now: OffsetDateTime = OffsetDateTime.now()): String =
        GeneratedFileNames.create(kind.prefix, ".txt", now)

    private fun shareFileName(kind: ReportKind): String =
        GeneratedFileNames.create(kind.sharePrefix, ".txt", unique = true)

    suspend fun write(
        context: Context,
        uri: Uri,
        report: String,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            require(uri.scheme == ContentResolver.SCHEME_CONTENT) { "Report export requires a document content URI" }
            val output = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("Unable to open export destination")
            output.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(report)
            }
        }.onFailure(::rethrowUserOperationFatal).isSuccess
    }

    suspend fun prepare(
        context: Context,
        report: String,
        kind: ReportKind,
    ): ShareFile? {
        var inserted: Uri? = null
        var handedOff = false
        try {
            val file = runCatching {
                withContext(Dispatchers.IO) {
                    publicationMutex.withLock {
                        val resolver = context.contentResolver
                        val uri = insertPendingReport(resolver, kind)
                        inserted = uri
                        writeAndPublishReport(resolver, uri, report)
                        pruneAfterShare(context, kind, uri)
                        if (BuildConfig.DEBUG && kind == ReportKind.DIAGNOSTIC) {
                            DiagShareDiagnostics.logPreparedReport(resolver, uri, SHARE_PATH)
                        }
                        ShareFile(uri)
                    }
                }
            }.onFailure { error ->
                rethrowUserOperationFatal(error)
                if (BuildConfig.DEBUG && kind == ReportKind.DIAGNOSTIC) {
                    DiagShareDiagnostics.logPrepareFailure(error)
                }
            }.getOrNull() ?: return null
            // withContext may cancel on return from IO even after publication.
            // Ownership transfers only when the caller actually receives the file.
            handedOff = true
            return file
        } finally {
            if (!handedOff) inserted?.let { discard(context, ShareFile(it)) }
        }
    }

    // Only new, explicitly managed share names are eligible; legacy names may be user exports.
    private fun pruneAfterShare(context: Context, kind: ReportKind, current: Uri) {
        runCatching { prune(context, kind, current) }.onFailure { error ->
            rethrowUserOperationFatal(error)
            if (BuildConfig.DEBUG && kind == ReportKind.DIAGNOSTIC) DiagShareDiagnostics.logCleanupFailure(error)
        }
    }

    private fun insertPendingReport(resolver: ContentResolver, kind: ReportKind): Uri {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, shareFileName(kind))
            put(MediaStore.MediaColumns.MIME_TYPE, MIME_TYPE)
            put(MediaStore.MediaColumns.RELATIVE_PATH, SHARE_PATH)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return resolver.insert(COLLECTION, values)
            ?: error("Unable to create managed report")
    }

    private fun writeAndPublishReport(resolver: ContentResolver, uri: Uri, report: String) {
        val output = resolver.openOutputStream(uri, "w")
            ?: error("Unable to open managed report")
        output.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write(report)
        }
        val publish = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_PENDING, 0)
        }
        if (resolver.update(uri, publish, null, null) <= 0) {
            error("Unable to publish managed report")
        }
    }

    suspend fun discard(context: Context, file: ShareFile) {
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching {
                context.contentResolver.delete(file.uri, null, null)
            }.onFailure(::rethrowUserOperationFatal)
        }
    }

    /** Query only possible managed shares; pruning never trusts a filename prefix alone. */
    private fun queryManagedShares(
        resolver: ContentResolver,
        context: Context,
        kind: ReportKind,
    ): List<StoredShare> {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.SIZE,
        )
        val selection =
            "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND " +
                "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND " +
                "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=? AND " +
                "${MediaStore.MediaColumns.IS_PENDING}=0 AND " +
                "${MediaStore.MediaColumns.IS_TRASHED}=0"
        val args = arrayOf(
            SHARE_PATH,
            "${kind.sharePrefix}%",
            context.packageName,
        )
        val reports = mutableListOf<StoredShare>()

        resolver.query(
            COLLECTION,
            projection,
            selection,
            args,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val dateCol =
                cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)

            while (cursor.moveToNext()) {
                val name = cursor.getString(nameCol) ?: continue
                if (!GeneratedFileNames.isManagedShareName(name, kind.sharePrefix)) continue
                reports += StoredShare(
                    name = name,
                    size = cursor.getLong(sizeCol),
                    uri = ContentUris.withAppendedId(
                        COLLECTION,
                        cursor.getLong(idCol),
                    ),
                    addedSec = cursor.getLong(dateCol),
                )
            }
        }

        return reports
    }

    private fun prune(context: Context, kind: ReportKind, current: Uri) {
        val resolver = context.contentResolver
        val reports = queryManagedShares(resolver, context, kind)
        val nowMillis = System.currentTimeMillis()
        val fresh = reports.filter { it.uri != current }.filter { report ->
            val addedMs = TimeUnit.SECONDS.toMillis(report.addedSec)
            val expired =
                report.addedSec > 0 &&
                    nowMillis - addedMs > MAX_AGE_MS
            if (expired) {
                runCatching { deleteOwnedReport(resolver, context, report) }
                    .onFailure(::rethrowUserOperationFatal)
            }
            !expired
        }

        fresh
            .drop(MAX_FILES - 1)
            .forEach { report ->
                runCatching { deleteOwnedReport(resolver, context, report) }
                    .onFailure(::rethrowUserOperationFatal)
            }
    }

    /** Recheck the original MediaStore ownership and metadata when deleting. */
    private fun deleteOwnedReport(resolver: ContentResolver, context: Context, report: StoredShare) {
        resolver.delete(
            report.uri,
            "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND " +
                "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=? AND " +
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND " +
                "${MediaStore.MediaColumns.DATE_ADDED}=? AND " +
                "${MediaStore.MediaColumns.SIZE}=? AND " +
                "${MediaStore.MediaColumns.IS_PENDING}=0 AND " +
                "${MediaStore.MediaColumns.IS_TRASHED}=0",
            arrayOf(SHARE_PATH, context.packageName, report.name,
                report.addedSec.toString(), report.size.toString()),
        )
    }

    internal data class ShareFile(
        val uri: Uri,
    )

    private data class StoredShare(
        val uri: Uri,
        val name: String,
        val addedSec: Long,
        val size: Long,
    )
}
