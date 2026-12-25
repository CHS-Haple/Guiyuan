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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chaners.guiyuan.BuildConfig
import com.chaners.guiyuan.R
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONObject

private const val PREFS = "guiyuan_release_download"
private const val RECORD = "record"
private const val SAVED_NOTICE = "saved_notice"
private const val DOWNLOAD_FOLDER = "Guiyuan/"
private const val APK_MIME = "application/vnd.android.package-archive"

internal enum class DownloadPhase { Idle, Pending, Running, Paused, Verifying, Ready, Failed }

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
            if (!destination.startsWith(DOWNLOAD_FOLDER)) return null
            val fileName = destination.removePrefix(DOWNLOAD_FOLDER)
            if (fileName != asset.name) {
                if (!fileName.endsWith("-" + asset.name)) return null
                UUID.fromString(fileName.removeSuffix("-" + asset.name))
            }
            val id = json.getLong("id").takeIf { it > 0 } ?: return null
            DownloadRecord(id, release, destination)
            }.getOrNull()
        }
    }
}

private data class PlatformDownload(val status: Int, val downloaded: Long, val total: Long)

/** Android owns the transfer; only its identifier and verified public asset metadata are retained. */
internal class ReleaseDownloadState(private val context: Context) {
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private var record by mutableStateOf(prefs.getString(RECORD, null)?.let { DownloadRecord.decode(it) })
    val activeId: Long? get() = record?.id
    val activeRelease: StableRelease? get() = record?.release
    val savedPath: String? get() = record?.let { "Download/" + it.destination }

    fun markSavedNotice(): Boolean {
        val current = record ?: return false
        if (progress.phase != DownloadPhase.Ready || prefs.getLong(SAVED_NOTICE, -1L) == current.id) return false
        prefs.edit().putLong(SAVED_NOTICE, current.id).apply()
        return true
    }

    var progress by mutableStateOf(DownloadProgress(if (record == null) DownloadPhase.Idle else DownloadPhase.Pending))
        private set

    fun start(release: StableRelease) {
        val asset = release.asset ?: return
        val url = release.downloadUrl() ?: return
        if (!isNewer(release)) return
        if (manager == null) {
            progress = DownloadProgress(DownloadPhase.Failed)
            return
        }
        if (record?.release?.asset == asset && progress.phase != DownloadPhase.Failed) return
        val previous = record
        if (progress.phase == DownloadPhase.Ready) clearTracking() else cancel()
        if (record != null) return
        val canonical = DOWNLOAD_FOLDER + asset.name
        val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val destination = if (previous?.destination == canonical || File(publicDir, canonical).exists()) {
            DOWNLOAD_FOLDER + UUID.randomUUID() + "-" + asset.name
        } else canonical
        try {
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(asset.name)
                .setMimeType(APK_MIME)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, destination)
            val id = manager.enqueue(request)
            val next = DownloadRecord(id, release, destination)
            // Record platform identity before reporting the transfer, including sudden app exit.
            if (prefs.edit().putString(RECORD, next.encode()).commit()) {
                record = next
                progress = DownloadProgress(DownloadPhase.Pending)
            } else {
                manager.remove(id)
                progress = DownloadProgress(DownloadPhase.Failed)
            }
        } catch (_: RuntimeException) {
            progress = DownloadProgress(DownloadPhase.Failed)
        }
    }

    fun cancel() {
        record?.let {
            if (runCatching { manager?.remove(it.id) }.isFailure) {
                progress = DownloadProgress(DownloadPhase.Failed)
                return
            }
        }
        clearTracking()
    }

    private fun clearTracking() {
        record?.let { releaseInstallFile(context, it.id).delete() }
        record = null
        prefs.edit().remove(RECORD).remove(SAVED_NOTICE).apply()
        progress = DownloadProgress()
    }

    /** Returns true only while the system download needs visible progress observation. */
    suspend fun refresh(): Boolean {
        val current = record ?: return false
        val transfer = runInterruptible(Dispatchers.IO) { query(current.id) }
        if (record?.id != current.id) return false
        if (!isNewer(current.release)) {
            // A completed public APK belongs to the user; do not delete it after upgrade.
            if (transfer?.status == DownloadManager.STATUS_SUCCESSFUL) clearTracking() else cancel()
            return false
        }
        return when (transfer?.status) {
            DownloadManager.STATUS_PENDING -> reportTransfer(DownloadPhase.Pending, transfer)
            DownloadManager.STATUS_RUNNING -> reportTransfer(DownloadPhase.Running, transfer)
            DownloadManager.STATUS_PAUSED -> reportTransfer(DownloadPhase.Paused, transfer)
            DownloadManager.STATUS_SUCCESSFUL -> {
                progress = DownloadProgress(DownloadPhase.Verifying)
                val verified = runInterruptible(Dispatchers.IO) { verifiedFile(current) }
                if (record?.id == current.id) {
                    progress = DownloadProgress(if (verified != null) DownloadPhase.Ready else DownloadPhase.Failed)
                }
                false
            }
            else -> {
                progress = DownloadProgress(DownloadPhase.Failed)
                false
            }
        }
    }

    private fun reportTransfer(phase: DownloadPhase, transfer: PlatformDownload): Boolean {
        progress = DownloadProgress(phase, transfer.downloaded, transfer.total)
        return true
    }

    private fun query(id: Long): PlatformDownload? = runCatching {
        manager?.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
            if (!cursor.moveToFirst()) null else PlatformDownload(
                cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
            )
        }
    }.getOrNull()

    private fun isNewer(release: StableRelease): Boolean =
        compareRelease(BuildConfig.VERSION_NAME, BuildConfig.BUILD_ID, release) == ReleaseComparison.UpdateAvailable

    private fun verifiedFile(current: DownloadRecord): File? =
        manager?.let { verifyDownloadedRelease(context, it, current.id, current.release) }

    /** This is invoked exclusively by the user's Install now button. Android owns confirmation. */
    suspend fun install(): Int? {
        val current = record ?: return R.string.update_download_failed
        if (progress.phase != DownloadPhase.Ready || !isNewer(current.release)) return R.string.update_download_failed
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
        progress = DownloadProgress(DownloadPhase.Verifying)
        val verified = runInterruptible(Dispatchers.IO) { verifiedFile(current) }
        if (record?.id != current.id) return R.string.update_download_failed
        if (verified == null) {
            progress = DownloadProgress(DownloadPhase.Failed)
            return R.string.update_download_failed
        }
        progress = DownloadProgress(DownloadPhase.Ready)
        return try {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".release-files", verified)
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
