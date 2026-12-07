package com.chaners.guiyuan.system

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.chaners.guiyuan.settings.OnboardingPrefs

private val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
private val columns = arrayOf("_id", "_display_name", "date_added", "_size")
private val owned = "relative_path=? AND owner_package_name=? AND is_pending=0 AND is_trashed=0"

private fun ownedArgs(context: Context) = arrayOf("${PerfettoTraceCapture.outputDirectory}/", context.packageName)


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


internal fun overBudgetTraceRecords(context: Context, records: List<PerformanceResultSnapshot>): Set<String> {
    if (OnboardingPrefs.readingRequirements(context).privacy) return emptySet()
    val rows = query(context, null) ?: return emptySet()
    val references = records.map { TraceRetentionPolicy.Record(it.id, linkedNames(it)) }
    return TraceRetentionPolicy.overBudget(references, rows)
}

internal fun pruneUnreferencedTraces(context: Context, records: List<PerformanceResultSnapshot>) {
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

internal fun matchingTraceUri(context: Context, name: String, bytes: Long): Uri? {
    val rows = query(context, name) ?: error("Trace query unavailable")
    if (rows.isEmpty()) return null
    val row = rows.single()
    if (row.bytes != bytes) error("Trace metadata changed")
    return ContentUris.withAppendedId(collection, row.id)
}
