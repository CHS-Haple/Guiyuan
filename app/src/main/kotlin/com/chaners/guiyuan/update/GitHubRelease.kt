package com.chaners.guiyuan.update

import com.chaners.guiyuan.BuildConfig
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal const val MAX_RELEASE_METADATA_BYTES = 512 * 1024
private const val RELEASE_PAGE = "https://github.com/CHS-Haple/Guiyuan/releases/tag/"
private const val RELEASE_DOWNLOAD = "https://github.com/CHS-Haple/Guiyuan/releases/download/"
private val sha256Pattern = Regex("[0-9a-f]{64}")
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
    data class Success(val release: StableRelease, val history: List<HistoricalReleaseNote>? = null) : ReleaseCheck
    data class Failed(
        val reason: UpdateFailure,
        val httpStatus: Int? = null,
        val retryAtMillis: Long? = null,
        val legacyManifestMissing: Boolean = false,
    ) : ReleaseCheck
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
