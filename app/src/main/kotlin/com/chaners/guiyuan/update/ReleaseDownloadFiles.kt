package com.chaners.guiyuan.update

import java.util.UUID

internal const val DOWNLOAD_FOLDER = "Guiyuan/"

/** Keep the official basename except when an actual file already occupies it. */
internal fun chooseDownloadDestination(assetName: String, exists: (String) -> Boolean): String {
    val canonical = DOWNLOAD_FOLDER + assetName
    if (!exists(canonical)) return canonical
    val stem = assetName.removeSuffix(".apk")
    return generateSequence(1) { it + 1 }
        .map { "$DOWNLOAD_FOLDER$stem ($it).apk" }
        .first { !exists(it) }
}

/** Only the official name, a numbered collision name, or an existing legacy record is admitted. */
internal fun validDownloadDestination(destination: String, assetName: String): Boolean {
    if (!destination.startsWith(DOWNLOAD_FOLDER)) return false
    val name = destination.removePrefix(DOWNLOAD_FOLDER)
    if (name == assetName) return true
    val stem = Regex.escape(assetName.removeSuffix(".apk"))
    if (Regex("$stem \\([1-9][0-9]*\\)\\.apk").matches(name)) return true
    if (!name.endsWith("-$assetName")) return false
    return runCatching { UUID.fromString(name.removeSuffix("-$assetName")) }.isSuccess
}
