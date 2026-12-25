package com.chaners.guiyuan.update

import android.app.DownloadManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.HexFormat

class ReleaseFileProvider : FileProvider()

internal fun releaseInstallFile(context: Context, id: Long): File =
    File(File(context.cacheDir, "release-install"), "$id.apk")

/** The user's public APK is read through its system download identity. Only a verified private
 * copy is presented to the system installer, so another app cannot replace the public file. */
internal fun verifyDownloadedRelease(
    context: Context,
    manager: DownloadManager,
    id: Long,
    release: StableRelease,
): File? {
    val asset = release.asset ?: return null
    val privateFile = releaseInstallFile(context, id)
    val valid = runCatching {
        privateFile.parentFile?.mkdirs()
        copyDownloadedApk(manager, id, privateFile, asset.size) &&
            privateFile.length() == asset.size && matchesDigest(privateFile, asset.sha256) &&
            matchesInstalledPackage(context, privateFile, release.version)
    }.getOrDefault(false)
    if (!valid) {
        privateFile.delete()
        return null
    }
    return privateFile
}

private fun copyDownloadedApk(manager: DownloadManager, id: Long, file: File, expectedSize: Long): Boolean {
    return ParcelFileDescriptor.AutoCloseInputStream(manager.openDownloadedFile(id)).use { input ->
        file.outputStream().use { output -> copyExpectedSize(input, output, expectedSize) }
    }
}

private fun copyExpectedSize(input: InputStream, output: OutputStream, expectedSize: Long): Boolean {
    var written = 0L
    val buffer = ByteArray(32 * 1024)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        written += count
        if (written > expectedSize) return false
        output.write(buffer, 0, count)
    }
    return written == expectedSize
}

private fun matchesInstalledPackage(context: Context, file: File, version: String): Boolean {
    val pm = context.packageManager
    val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
    val candidate = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
    val installed = pm.getPackageInfo(context.packageName, flags)
    val installedSigners = installed.signingInfo?.apkContentsSigners?.toSet()?.takeIf { it.isNotEmpty() } ?: return false
    return candidate.packageName == context.packageName && candidate.versionName == version &&
        candidate.longVersionCode > installed.longVersionCode &&
        candidate.signingInfo?.apkContentsSigners?.toSet() == installedSigners
}

internal fun matchesDigest(file: File, expected: String): Boolean {
    return try {
        file.inputStream().use { stream -> sha256(stream) } == expected
    } catch (_: IOException) {
        false
    }
}

private fun sha256(stream: InputStream): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(32 * 1024)
    while (true) {
        val count = stream.read(buffer)
        if (count < 0) break
        digest.update(buffer, 0, count)
    }
    return HexFormat.of().formatHex(digest.digest())
}
