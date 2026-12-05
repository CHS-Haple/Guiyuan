package com.chaners.guiyuan.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import com.chaners.guiyuan.system.ReportFiles
import com.chaners.guiyuan.system.ReportKind
import com.chaners.guiyuan.system.rethrowUserOperationFatal
import com.chaners.guiyuan.system.DiagShareDiagnostics

/** The companion UI owns the chooser; ReportFiles owns MediaStore publication and cleanup. */
internal suspend fun shareReport(
    context: Context,
    report: String,
    shareTitle: String,
    kind: ReportKind,
): Boolean {
    val prepared = ReportFiles.prepare(context = context, report = report, kind = kind) ?: return false
    var launched = false
    try {
        return runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = ReportFiles.MIME_TYPE
                putExtra(Intent.EXTRA_STREAM, prepared.uri)
                clipData = ClipData.newUri(context.contentResolver, shareTitle, prepared.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (kind == ReportKind.DIAGNOSTIC) DiagShareDiagnostics.logIntent(sendIntent, prepared.uri)
            val chooserIntent = Intent.createChooser(sendIntent, shareTitle).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooserIntent)
            launched = true
            if (kind == ReportKind.DIAGNOSTIC) DiagShareDiagnostics.logChooser()
            true
        }.onFailure { error ->
            rethrowUserOperationFatal(error)
            if (kind == ReportKind.DIAGNOSTIC) DiagShareDiagnostics.logChooser(error)
        }.getOrDefault(false)
    } finally {
        if (!launched) ReportFiles.discard(context, prepared)
    }
}
