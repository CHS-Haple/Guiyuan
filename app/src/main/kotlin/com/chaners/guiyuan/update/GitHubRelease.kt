package com.chaners.guiyuan.update

import com.chaners.guiyuan.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONException
import org.json.JSONObject

// A fixed HTTPS URL object, never derived from a release response, preferences or user input.
private val releaseEndpoint = URI.create("https://api.github.com/repos/CHS-Haple/Guiyuan/releases/latest").toURL()
private const val RELEASE_PAGE = "https://github.com/CHS-Haple/Guiyuan/releases/tag/"
private const val RELEASE_DOWNLOAD = "https://github.com/CHS-Haple/Guiyuan/releases/download/"
private val sha256Pattern = Regex("[0-9a-f]{64}")
private const val MAX_RESPONSE_BYTES = 512 * 1024
private val versionPattern = Regex("[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5}")
internal fun validReleaseVersion(version: String): Boolean = versionPattern.matches(version)

private val buildPattern = Regex("([0-9]{8})-([0-9]{1,8})")

internal data class ReleaseBuild(val date: LocalDate, val sequence: Int) : Comparable<ReleaseBuild> {
    override fun compareTo(other: ReleaseBuild): Int =
        compareValuesBy(this, other, ReleaseBuild::date, ReleaseBuild::sequence)

    override fun toString(): String = "${date.format(DateTimeFormatter.BASIC_ISO_DATE)}-$sequence"

    companion object {
        fun parse(value: String): ReleaseBuild? {
            val match = buildPattern.matchEntire(value) ?: return null
            val date = runCatching { LocalDate.parse(match.groupValues[1], DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull()
                ?: return null
            return ReleaseBuild(date, match.groupValues[2].toInt())
        }
    }
}

internal data class ReleaseAsset(val name: String, val size: Long, val sha256: String) {
    companion object {
        fun verified(name: String, size: Long, digest: String): ReleaseAsset? {
            val hash = digest.removePrefix("sha256:")
            if (!digest.startsWith("sha256:") || !sha256Pattern.matches(hash) || size <= 0L) return null
            return ReleaseAsset(name, size, hash)
        }
    }
}

internal data class StableRelease(
    val version: String,
    val build: ReleaseBuild,
    val tag: String,
    val notes: String,
    val asset: ReleaseAsset? = null,
) {
    val pageUrl: String get() = RELEASE_PAGE + tag
    val identity: String get() = "$tag/$build"
    val assetName: String get() = "Guiyuan-$version-HyperOS-$build-release.apk"

    /** Only construct the exact official GitHub asset path after validating all segments. */
    fun downloadUrl(): String? {
        if (!validReleaseVersion(version) || (tag != "v$version" && tag != version)) return null
        val file = asset ?: return null
        if (file.name != assetName || ReleaseAsset.verified(file.name, file.size, "sha256:${file.sha256}") == null) return null
        return RELEASE_DOWNLOAD + tag + "/" + assetName
    }
}

internal enum class ReleaseComparison { UpdateAvailable, Current, InstalledNewer, Unknown }

/** One installed identity for check presentation, download admission and installer handoff. */
internal fun compareInstalledRelease(release: StableRelease): ReleaseComparison =
    compareRelease(BuildConfig.VERSION_NAME, BuildConfig.BUILD_ID, release)

internal fun compareRelease(installedVersion: String, installedBuild: String, release: StableRelease): ReleaseComparison {
    val localBuild = ReleaseBuild.parse(installedBuild) ?: return ReleaseComparison.Unknown
    if (!validReleaseVersion(installedVersion)) return ReleaseComparison.Unknown
    if (release.build < localBuild) return ReleaseComparison.InstalledNewer
    val versionOrder = compareReleaseVersions(release.version, installedVersion) ?: return ReleaseComparison.Unknown
    return when {
        versionOrder < 0 -> ReleaseComparison.InstalledNewer
        release.build > localBuild -> ReleaseComparison.UpdateAvailable
        versionOrder == 0 -> ReleaseComparison.Current
        else -> ReleaseComparison.Unknown
    }
}

internal enum class UpdateFailure { NoRelease, RateLimited, AccessDenied, Network, InvalidRelease }

internal sealed interface ReleaseCheck {
    data class Success(val release: StableRelease) : ReleaseCheck
    data class Failed(
        val reason: UpdateFailure,
        val httpStatus: Int? = null,
        val retryAtMillis: Long? = null,
    ) : ReleaseCheck
}

/** Only the repository's public stable Release, never an arbitrary URL from its payload. */
internal fun parseStableRelease(json: String): ReleaseCheck = try {
    parseStableRelease(JSONObject(json))
} catch (_: JSONException) {
    ReleaseCheck.Failed(UpdateFailure.InvalidRelease)
}

private fun parseStableRelease(release: JSONObject): ReleaseCheck {
    if (release.getBoolean("draft") || release.getBoolean("prerelease")) {
        return ReleaseCheck.Failed(UpdateFailure.InvalidRelease)
    }
    val tag = release.getString("tag_name")
    val version = tag.removePrefix("v")
    if (!validReleaseVersion(version)) return ReleaseCheck.Failed(UpdateFailure.InvalidRelease)
    val assets = release.getJSONArray("assets")
    val prefix = "Guiyuan-$version-HyperOS-"
    val suffix = "-release.apk"
    val matches = (0 until assets.length()).mapNotNull { index ->
        val asset = assets.getJSONObject(index)
        val name = asset.getString("name")
        if (asset.optString("state") == "uploaded" && name.startsWith(prefix) && name.endsWith(suffix)) {
            ReleaseBuild.parse(name.removePrefix(prefix).removeSuffix(suffix))?.let { it to asset }
        } else null
    }
    val (build, file) = matches.singleOrNull() ?: return ReleaseCheck.Failed(UpdateFailure.InvalidRelease)
    val download = ReleaseAsset.verified(file.getString("name"), file.optLong("size"), file.optString("digest"))

    val notes = if (release.isNull("body")) "" else release.optString("body")
    return ReleaseCheck.Success(StableRelease(version, build, tag, notes, download))
}

/** Bounded HTTP transport shared by the official release check and read-only history. */
private sealed interface ReleasePayload {
    data class Body(val json: String) : ReleasePayload
    data class Failed(val failure: ReleaseCheck.Failed) : ReleasePayload
}

private suspend fun fetchReleasePayload(endpoint: java.net.URL, maxBytes: Int): ReleasePayload = runInterruptible(Dispatchers.IO) {
    try {
        val connection = endpoint.openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "Guiyuan-UpdateCheck")
            when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val bytes = connection.inputStream.use { it.readNBytes(maxBytes + 1) }
                    if (bytes.size > maxBytes) ReleasePayload.Failed(ReleaseCheck.Failed(UpdateFailure.InvalidRelease))
                    else ReleasePayload.Body(bytes.toString(Charsets.UTF_8))
                }
                else -> ReleasePayload.Failed(releaseHttpFailure(connection))
            }
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        ReleasePayload.Failed(ReleaseCheck.Failed(UpdateFailure.Network))
    }
}

internal suspend fun fetchStableRelease(): ReleaseCheck =
    when (val result = fetchReleasePayload(releaseEndpoint, MAX_RESPONSE_BYTES)) {
        is ReleasePayload.Body -> parseStableRelease(result.json)
        is ReleasePayload.Failed -> result.failure
    }

private const val HISTORY_PAGE_SIZE = 30
private const val HISTORY_PAGE_LIMIT = 3
private const val HISTORY_RESPONSE_BYTES = 2 * 1024 * 1024

/** Never follow response-supplied URLs. An incomplete bounded scan is not a complete history. */
internal suspend fun fetchReleaseHistory(): ReleaseHistoryFetch {
    val entries = mutableListOf<HistoricalReleaseNote>()
    for (page in 1..HISTORY_PAGE_LIMIT) {
        val endpoint = URI.create("https://api.github.com/repos/CHS-Haple/Guiyuan/releases?per_page=$HISTORY_PAGE_SIZE&page=$page").toURL()
        when (val result = fetchReleasePayload(endpoint, HISTORY_RESPONSE_BYTES)) {
            is ReleasePayload.Failed -> return ReleaseHistoryFetch.Failed(result.failure)
            is ReleasePayload.Body -> {
                val parsed = parseReleaseHistoryPage(result.json)
                    ?: return ReleaseHistoryFetch.Failed(ReleaseCheck.Failed(UpdateFailure.InvalidRelease))
                entries.addAll(parsed.entries)
                if (parsed.count < HISTORY_PAGE_SIZE) return ReleaseHistoryFetch.Success(entries)
            }
        }
    }
    return ReleaseHistoryFetch.Failed(ReleaseCheck.Failed(UpdateFailure.InvalidRelease))
}

/** The current release has bilingual sections; fall back to the original notes if either is absent. */
internal fun localizedReleaseNotes(notes: String, chinese: Boolean): String {
    val lines = notes.lines()
    val zh = lines.indexOfFirst { it.trim() == "### 简体中文" }
    val en = lines.indexOfFirst { it.trim() == "### English" }
    if (zh < 0 || en < 0) return notes.trim()
    val start = if (chinese) zh else en
    val other = if (chinese) en else zh
    return lines.subList(start + 1, if (other > start) other else lines.size)
        .joinToString("\n").trim().ifEmpty { notes.trim() }
}

/** Join GitHub's source-wrapped paragraphs, keeping section headings and individual bullets. */
internal fun releaseNoteParagraphs(notes: String): List<String> = buildList {
    val paragraph = StringBuilder()
    fun flush() {
        if (paragraph.isNotEmpty()) add(paragraph.toString())
        paragraph.clear()
    }
    val lines = notes.lines()
    lines.forEachIndexed { index, raw ->
        val line = raw.trim()
        if (line.isEmpty()) {
            val next = lines.getOrNull(index + 1)
            val bullet = paragraph.startsWith("- ")
            val titleOnly = paragraph.toString().removePrefix("- ").let { it.startsWith("**") && it.endsWith("**") && it.count { char -> char == '*' } == 4 }
            val continuation = next != null && next.isNotBlank() &&
                !next.trimStart().startsWith("- ") && !next.trimStart().startsWith("#") &&
                (next.first().isWhitespace() || titleOnly)
            if ((!bullet && !titleOnly) || !continuation) flush()
        } else {
            if (line.startsWith("#") || line.startsWith("- ")) flush()
            if (paragraph.isNotEmpty()) paragraph.append(' ')
            paragraph.append(line)
            if (line.startsWith("#")) flush()
        }
    }
    flush()
}
