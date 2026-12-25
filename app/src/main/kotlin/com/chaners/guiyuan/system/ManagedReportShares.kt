package com.chaners.guiyuan.system

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.util.concurrent.TimeUnit

/** Retention is limited to the explicitly managed share collection, never manual exports. */
internal object ManagedReportShares {
    private const val MAX_FILES = 3
    private val MAX_AGE_MS = TimeUnit.HOURS.toMillis(24)
    val SHARE_PATH = "${Environment.DIRECTORY_DOWNLOADS}/Guiyuan/"
    val COLLECTION =
        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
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

    fun prune(context: Context, kind: ReportKind, current: Uri) {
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

    private data class StoredShare(
        val uri: Uri,
        val name: String,
        val addedSec: Long,
        val size: Long,
    )
}
