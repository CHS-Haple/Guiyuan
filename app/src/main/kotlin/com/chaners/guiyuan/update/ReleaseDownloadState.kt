package com.chaners.guiyuan.update

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chaners.guiyuan.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

private const val PREFS = "guiyuan_release_download"
private const val RECORD = "record"
private const val APK_MIME = "application/vnd.android.package-archive"

internal enum class DownloadPhase {
    Idle, Pending, Running, Paused, Verifying, Ready, StatusUnknown, Failed, Missing, Unreadable, VerificationFailed, AssetUnavailable;

    val canRetry: Boolean get() = this == Failed || this == Unreadable || this == VerificationFailed
    val canCancel: Boolean get() = this == Pending || this == Running || this == Paused
    val ownsAction: Boolean get() = canCancel || this == Verifying || this == Ready || this == StatusUnknown
}

/** Missing files have no owned transfer; a stale failure never authorizes a new download. */
internal fun downloadActionPhase(phase: DownloadPhase, hasActive: Boolean, matchesDownloadCandidate: Boolean): DownloadPhase = when {
    phase.ownsAction && hasActive -> phase
    phase.canRetry && matchesDownloadCandidate -> phase
    phase == DownloadPhase.AssetUnavailable && hasActive -> phase
    else -> DownloadPhase.Idle
}

internal fun DownloadPhase.installValidationMessage(): Int? = when (this) {
    DownloadPhase.Missing -> R.string.update_download_missing
    DownloadPhase.Unreadable -> R.string.update_download_unreadable
    DownloadPhase.VerificationFailed -> R.string.update_verification_failed
    else -> null
}

internal data class DownloadProgress(
    val phase: DownloadPhase = DownloadPhase.Idle,
    val downloaded: Long = 0L,
    val total: Long = -1L,
) {
    val fraction: Float? get() = if (total > 0L && downloaded >= 0L) {
        (downloaded.toDouble() / total).coerceIn(0.0, 1.0).toFloat()
    } else null
    val percent: Int? get() = fraction?.let { (it * 100).toInt() }
}

internal fun assetUnavailableHttpStatus(reason: Int): Boolean = reason == 401 || reason == 403 || reason == 404 || reason == 410

internal fun transferProgress(phase: DownloadPhase, downloaded: Long, expectedSize: Long, previous: DownloadProgress) =
    DownloadProgress(phase, downloaded.takeIf { it >= 0L } ?: previous.downloaded.coerceAtLeast(0L), expectedSize)

private data class DownloadRecord(val id: Long, val release: StableRelease, val destination: String) {
    fun encode(): String {
        val asset = requireNotNull(release.asset)
        return JSONObject()
            .put("id", id).put("tag", release.tag).put("version", release.version)
            .put("build", release.build.toString()).put("name", asset.name)
            .put("size", asset.size).put("sha256", asset.sha256).put("destination", destination).toString()
    }

    companion object {
        fun decode(raw: String): DownloadRecord? {
            return runCatching {
                val json = JSONObject(raw)
                val asset = ReleaseAsset.verified(
                    json.getString("name"), json.getLong("size"), "sha256:" + json.getString("sha256"),
                ) ?: return null
                val build = ReleaseBuild.parse(json.getString("build")) ?: return null
                val release = StableRelease(json.getString("version"), build, json.getString("tag"), "", asset)
                if (release.downloadUrl() == null) return null
                val destination = json.getString("destination")
                if (!validDownloadDestination(destination, asset.name)) return null
                val id = json.getLong("id").takeIf { it > 0 } ?: return null
                DownloadRecord(id, release, destination)
            }.getOrNull()
        }
    }
}

private data class PlatformDownload(val status: Int, val downloaded: Long, val reason: Int)

/** Android owns the transfer; only its identifier and verified public asset metadata are retained. */
internal class ReleaseDownloadState(
    private val context: Context,
    private val onAssetUnavailable: (StableRelease) -> Unit,
) {
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private var record by mutableStateOf(prefs.getString(RECORD, null)?.let { DownloadRecord.decode(it) })
    val activeId: Long? get() = record?.id
    val activeRelease: StableRelease? get() = record?.release
    private val transferMutex = Mutex()

    var observationRequest by mutableIntStateOf(0)
        private set

    fun retryStatus() {
        if (progress.phase == DownloadPhase.StatusUnknown) observationRequest++
    }

    var progress by mutableStateOf(record?.let { DownloadProgress(DownloadPhase.Pending, total = it.release.asset?.size ?: -1L) }
        ?: DownloadProgress())
        private set

    /** A user-initiated new check can supersede a definitively unavailable asset. */
    fun prepareForCheck() {
        if (progress.phase == DownloadPhase.AssetUnavailable) clearTracking()
    }

    suspend fun start(release: StableRelease) = transferMutex.withLock { startLocked(release) }

    private suspend fun startLocked(release: StableRelease) {
        val asset = release.asset ?: return
        val url = release.downloadUrl() ?: return
        if (compareInstalledRelease(release) != ReleaseComparison.UpdateAvailable) return
        if (record != null && !progress.phase.canRetry) return
        if (manager == null) {
            progress = DownloadProgress(if (record == null) DownloadPhase.Failed else DownloadPhase.StatusUnknown)
            return
        }
        record?.let { retireForRetry(it) }
        if (record != null) return
        val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        try {
            val destination = chooseDownloadDestination(asset.name) { File(publicDir, it).exists() }
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(destination.removePrefix(DOWNLOAD_FOLDER))
                .setMimeType(APK_MIME)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, destination)
            val id = manager.enqueue(request)
            val next = DownloadRecord(id, release, destination)
            // Record platform identity before reporting the transfer, including sudden app exit.
            if (prefs.edit().putString(RECORD, next.encode()).commit()) {
                record = next
                progress = DownloadProgress(DownloadPhase.Pending, total = asset.size)
            } else {
                manager.remove(id)
                progress = DownloadProgress(DownloadPhase.Failed)
            }
        } catch (_: RuntimeException) {
            progress = DownloadProgress(DownloadPhase.Failed)
        }
    }

    /** Retire an old failed task only after its identity and current system status are known. */
    private suspend fun retireForRetry(previous: DownloadRecord) {
        // A completed public file belongs to the user, even when verification failed.
        if (progress.phase == DownloadPhase.VerificationFailed || progress.phase == DownloadPhase.Unreadable) {
            clearTracking()
            return
        }
        val transfer = readTransfer(previous.id)
        if (record?.id != previous.id) return
        if (transfer.isFailure) {
            progress = DownloadProgress(DownloadPhase.StatusUnknown)
            return
        }
        val entry = transfer.getOrNull()
        when (entry?.status) {
            null -> clearTracking()
            DownloadManager.STATUS_FAILED -> {
                if (assetUnavailableHttpStatus(entry.reason)) applyTransfer(previous, entry)
                else removeTransfer(previous.id)
            }
            else -> if (applyTransfer(previous, entry)) observationRequest++
        }
    }

    suspend fun cancel(id: Long): Unit = transferMutex.withLock {
        val current = record?.takeIf { it.id == id } ?: return@withLock
        if (!progress.phase.canCancel) return@withLock
        val transfer = readTransfer(id)
        if (record?.id != id) return@withLock
        if (transfer.isFailure) {
            progress = DownloadProgress(DownloadPhase.StatusUnknown)
            return@withLock
        }
        val entry = transfer.getOrNull()
        // The task may have finished while the confirmation dialog was open.
        when (entry?.status) {
            DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED -> removeTransfer(id)
            else -> {
                applyTransfer(current, entry)
                Unit
            }
        }
    }

    private fun removeTransfer(id: Long) {
        if (runCatching { requireNotNull(manager).remove(id) }.isFailure) {
            progress = DownloadProgress(DownloadPhase.StatusUnknown)
            return
        }
        clearTracking()
    }

    private fun clearTracking() {
        record?.let { clearReleaseInstallFiles(context, it.id) }
        record = null
        prefs.edit().remove(RECORD).remove("saved_notice").apply()
        progress = DownloadProgress()
    }

    /** Returns true only while the system download needs visible progress observation. */
    suspend fun refresh(): Boolean = transferMutex.withLock { refreshLocked() }

    private suspend fun refreshLocked(): Boolean {
        val current = record ?: return false
        val transfer = readTransfer(current.id)
        if (record?.id != current.id) return false
        if (transfer.isFailure) {
            // A failed query is not evidence of transfer failure or file deletion.
            progress = DownloadProgress(DownloadPhase.StatusUnknown)
            return false
        }
        return applyTransfer(current, transfer.getOrNull())
    }

    private suspend fun applyTransfer(current: DownloadRecord, entry: PlatformDownload?): Boolean {
        if (compareInstalledRelease(current.release) != ReleaseComparison.UpdateAvailable) {
            when (entry?.status) {
                null, DownloadManager.STATUS_SUCCESSFUL -> clearTracking()
                DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED,
                DownloadManager.STATUS_FAILED -> removeTransfer(current.id)
                else -> progress = DownloadProgress(DownloadPhase.StatusUnknown)
            }
            return false
        }
        return when (entry?.status) {
            DownloadManager.STATUS_PENDING -> reportTransfer(current, DownloadPhase.Pending, entry)
            DownloadManager.STATUS_RUNNING -> reportTransfer(current, DownloadPhase.Running, entry)
            DownloadManager.STATUS_PAUSED -> reportTransfer(current, DownloadPhase.Paused, entry)
            DownloadManager.STATUS_SUCCESSFUL -> {
                val size = requireNotNull(current.release.asset).size
                // Keep a previously verified state stable during a refresh; install() rechecks the bytes.
                if (progress.phase != DownloadPhase.Ready) progress = DownloadProgress(DownloadPhase.Verifying, size, size)
                val verified = runInterruptible(Dispatchers.IO) { verifyDownloadedRelease(context, manager, current.id, current.release) }
                if (record?.id == current.id) {
                    if (verified == DownloadPhase.Missing) clearTracking()
                    else progress = DownloadProgress(verified)
                } else clearReleaseInstallFiles(context, current.id)
                false
            }
            null -> {
                clearTracking()
                false
            }
            DownloadManager.STATUS_FAILED -> {
                val unavailable = assetUnavailableHttpStatus(entry.reason)
                if (unavailable) onAssetUnavailable(current.release)
                progress = DownloadProgress(if (unavailable) DownloadPhase.AssetUnavailable else DownloadPhase.Failed)
                false
            }
            else -> {
                progress = DownloadProgress(DownloadPhase.StatusUnknown)
                false
            }
        }
    }

    private fun reportTransfer(current: DownloadRecord, phase: DownloadPhase, transfer: PlatformDownload): Boolean {
        progress = transferProgress(phase, transfer.downloaded, requireNotNull(current.release.asset).size, progress)
        return true
    }

    private suspend fun readTransfer(id: Long): Result<PlatformDownload?> = runInterruptible(Dispatchers.IO) { query(id) }

    private fun query(id: Long): Result<PlatformDownload?> = runCatching {
        requireNotNull(requireNotNull(manager).query(DownloadManager.Query().setFilterById(id))).use { cursor ->
            if (!cursor.moveToFirst()) null else PlatformDownload(
                cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
            )
        }
    }

    /** This is invoked exclusively by the user's Install now button. Android owns confirmation. */
    suspend fun install(): Int? = transferMutex.withLock { installLocked() }

    private suspend fun installLocked(): Int? {
        val current = record ?: return R.string.update_download_missing
        if (progress.phase != DownloadPhase.Ready || compareInstalledRelease(current.release) != ReleaseComparison.UpdateAvailable) return null
        val verified = runInterruptible(Dispatchers.IO) { verifyDownloadedRelease(context, manager, current.id, current.release) }
        if (record?.id != current.id) {
            clearReleaseInstallFiles(context, current.id)
            return null
        }
        if (verified != DownloadPhase.Ready) {
            clearTracking()
            return verified.installValidationMessage()
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            return try {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                R.string.update_install_permission
            } catch (_: ActivityNotFoundException) {
                R.string.update_install_failed
            } catch (_: SecurityException) {
                R.string.update_install_failed
            }
        }
        return try {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".release-files", releaseInstallFile(context, current.id))
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK_MIME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            null
        } catch (_: ActivityNotFoundException) {
            R.string.update_install_failed
        } catch (_: SecurityException) {
            R.string.update_install_failed
        } catch (_: IllegalArgumentException) {
            R.string.update_install_failed
        }
    }
}
