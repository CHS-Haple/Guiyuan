package com.chaners.guiyuan.ui.screens

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerfettoTraceReceipt
import com.chaners.guiyuan.system.TraceCaptureStatus
import com.chaners.guiyuan.system.TraceFileStatus
import com.chaners.guiyuan.system.TraceFiles
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.preference.ArrowPreference

/** Check on entry, foreground return or managed cleanup; never poll or rewrite a receipt. */
@Composable
internal fun rememberTraceStatuses(receipts: List<PerfettoTraceReceipt>): Map<String, TraceFileStatus> {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val revision by TraceFiles.revision.collectAsState()
    var resumed by remember(lifecycle) { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumed++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val statuses by produceState(emptyMap<String, TraceFileStatus>(), context, receipts, revision to resumed) {
        value = emptyMap()
        value = buildMap {
            receipts.forEach { receipt ->
                if (receipt.valid() && receipt.status == TraceCaptureStatus.SAVED) {
                    val name = requireNotNull(receipt.savedName)
                    put(name, TraceFiles.status(context, name, requireNotNull(receipt.bytes)))
                }
            }
        }
    }
    return statuses
}

@Composable
internal fun SavedTraceFileRow(receipt: PerfettoTraceReceipt, detailed: Boolean) {
    val name = requireNotNull(receipt.savedName)
    val bytes = requireNotNull(receipt.bytes)
    val status = rememberTraceStatuses(listOf(receipt))[name]
    val statusRes = when (status) {
        TraceFileStatus.PRESENT -> R.string.performance_trace_saved_size
        TraceFileStatus.MISSING -> R.string.performance_trace_missing_size
        TraceFileStatus.UNVERIFIED -> R.string.performance_trace_unverified_size
        null -> R.string.performance_trace_checking_size
    }
    val size = Formatter.formatShortFileSize(LocalContext.current, bytes)
    BasicComponent(
        title = stringResource(R.string.performance_trace_result),
        summary = stringResource(statusRes, size),
        startAction = { SemanticLeadingIcon(
            if (status == TraceFileStatus.MISSING || status == TraceFileStatus.UNVERIFIED)
                R.drawable.ic_material_symbol_warning else performanceDetailIcon(R.string.performance_trace_result),
        ) },
        bottomAction = {
            TraceFileMetadata(name, detailed, status == TraceFileStatus.PRESENT)
        },
    )
    if (detailed) TraceExportRow(name, bytes, status == TraceFileStatus.PRESENT)
}

@Composable
private fun TraceFileMetadata(name: String, detailed: Boolean, present: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(start = PerformanceMetricStart),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MetricNote(if (present) R.string.performance_trace_directory else R.string.performance_trace_original_directory)
        if (detailed) {
            MetricCaption(stringResource(R.string.performance_trace_filename, name))
            MetricNote(R.string.performance_trace_retention)
        }
    }
}

@Composable
private fun TraceExportRow(name: String, bytes: Long, available: Boolean) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable(name) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable(name) { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val accepted = pending
        pending = false
        if (accepted && uri != null) {
            busy = true
            scope.launch {
                try {
                    message = if (TraceFiles.export(context, name, bytes, uri)) R.string.performance_trace_exported
                    else R.string.performance_trace_export_failed
                } finally {
                    busy = false
                }
            }
        }
    }
    val enabled = available && !busy && !pending
    ArrowPreference(
        title = stringResource(R.string.performance_trace_export),
        summary = if (busy) stringResource(R.string.performance_trace_exporting)
            else if (message != 0) stringResource(message) else null,
        enabled = enabled,
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_file_download, enabled = enabled) },
        onClick = {
            pending = true
            message = 0
            scope.launch {
                if (runCatchingUiOperation {
                        launcher.launch("Guiyuan-Trace-Export-" + name.removePrefix("Guiyuan-Trace-"))
                    }.isFailure) {
                    pending = false
                    message = R.string.performance_trace_export_failed
                }
            }
        },
    )
}
