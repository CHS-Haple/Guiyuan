package com.chaners.guiyuan.system

import android.content.Context
import android.net.Uri
import java.time.OffsetDateTime

/** Diagnostic naming adapter; file publication and cleanup are shared with performance reports. */
internal object DiagFiles {
    const val MIME_TYPE = ReportFiles.MIME_TYPE

    fun fileName(now: OffsetDateTime = OffsetDateTime.now()): String =
        ReportFiles.fileName(ReportKind.DIAGNOSTIC, now)

    suspend fun write(context: Context, uri: Uri, report: String): Boolean =
        ReportFiles.write(context, uri, report)
}
