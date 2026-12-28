package com.chaners.guiyuan.update

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

// GitHub's stable release-asset permalink; do not use a REST endpoint or payload URLs.
private val manifestEndpoint = URI.create("https://github.com/CHS-Haple/Guiyuan/releases/latest/download/update.json")
private val tagPath = Regex("/CHS-Haple/Guiyuan/releases/download/(v[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5})/update\\.json")

private fun trustedHttps(uri: URI): Boolean =
    uri.scheme.equals("https", ignoreCase = true) && uri.host != null &&
        uri.userInfo == null && uri.fragment == null && (uri.port == -1 || uri.port == 443)

internal fun manifestTag(uri: URI): String? =
    if (trustedHttps(uri) && uri.host.equals("github.com", ignoreCase = true) && uri.rawQuery == null) {
        tagPath.matchEntire(uri.rawPath)?.groupValues?.get(1)
    } else null

/** The observed official path is latest -> exact repository/tag -> this repository's release CDN. */
internal fun manifestRedirect(from: URI, location: String?): URI? {
    if (location == null) return null
    val next = runCatching { from.resolve(URI.create(location)) }.getOrNull() ?: return null
    if (!trustedHttps(next)) return null
    return when {
        from == manifestEndpoint -> next.takeIf { manifestTag(it) != null }
        manifestTag(from) != null -> next.takeIf {
            // The trusted repository/tag URL selects the asset; CDN paths and signed queries are opaque.
            it.host.equals("release-assets.githubusercontent.com", ignoreCase = true)
        }
        else -> null
    }
}

private fun invalidManifest() = ReleaseCheck.Failed(UpdateFailure.InvalidRelease)

/** History is presentation-only. A bad history entry cannot authorize or revoke an APK. */
internal fun parseManifestHistory(array: JSONArray?, latestVersion: String): List<HistoricalReleaseNote>? {
    if (array == null) return null
    val history = ArrayList<HistoricalReleaseNote>(array.length())
    var upper = latestVersion
    for (index in 0 until array.length()) {
        val item = array.optJSONObject(index) ?: return null
        val tag = item.opt("tag") as? String ?: return null
        val notes = item.opt("notes") as? String ?: return null
        val entry = HistoricalReleaseNote(tag, notes)
        if (compareReleaseVersions(entry.version, upper) != -1) return null
        history.add(entry)
        upper = entry.version
    }
    return history
}

/** Bind the body to the exact stable tag selected by GitHub, never trust a supplied URL. */
internal fun parseUpdateManifest(json: String, expectedTag: String): ReleaseCheck = try {
    parseUpdateManifest(JSONObject(json), expectedTag)
} catch (_: JSONException) {
    invalidManifest()
}

private fun parseUpdateManifest(json: JSONObject, expectedTag: String): ReleaseCheck {
    if (json.opt("schema") != 1) return invalidManifest()
    val tag = json.opt("tag") as? String ?: return invalidManifest()
    val version = tag.removePrefix("v")
    if (tag != expectedTag || tag != "v$version" || !validReleaseVersion(version)) return invalidManifest()
    val buildId = json.opt("build") as? String ?: return invalidManifest()
    val build = ReleaseBuild.parse(buildId) ?: return invalidManifest()
    if (build.toString() != buildId) return invalidManifest()
    val notes = json.opt("notes") as? String ?: return invalidManifest()
    val file = json.optJSONObject("apk") ?: return invalidManifest()
    val name = file.opt("name") as? String ?: return invalidManifest()
    val digest = file.opt("sha256") as? String ?: return invalidManifest()
    val size = when (val number = file.opt("size")) {
        is Int -> number.toLong()
        is Long -> number
        else -> return invalidManifest()
    }
    val asset = ReleaseAsset.verified(name, size, "sha256:$digest") ?: return invalidManifest()
    val release = StableRelease(version, build, tag, notes, asset)
    if (release.downloadUrl() == null) return invalidManifest()
    return ReleaseCheck.Success(release, parseManifestHistory(json.optJSONArray("history"), version))
}

internal suspend fun fetchStableRelease(): ReleaseCheck = runInterruptible(Dispatchers.IO) {
    try {
        fetchUpdateManifest()
    } catch (_: IOException) {
        ReleaseCheck.Failed(UpdateFailure.Network)
    }
}

private fun fetchUpdateManifest(): ReleaseCheck {
    var uri = manifestEndpoint
    var tag: String? = null
    repeat(3) {
        val connection = uri.toURL().openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "Guiyuan-UpdateCheck")
            when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val expected = tag ?: return invalidManifest()
                    val bytes = connection.inputStream.use { it.readNBytes(MAX_RELEASE_METADATA_BYTES + 1) }
                    if (bytes.size > MAX_RELEASE_METADATA_BYTES) return invalidManifest()
                    return parseUpdateManifest(bytes.toString(Charsets.UTF_8), expected)
                }
                301, 302, 303, 307, 308 -> {
                    uri = manifestRedirect(uri, connection.getHeaderField("Location")) ?: return invalidManifest()
                    if (tag == null) tag = manifestTag(uri) ?: return invalidManifest()
                }
                else -> {
                    val failure = releaseHttpFailure(connection)
                    return if (legacyManifestMissing(uri, connection.responseCode)) {
                        failure.copy(legacyManifestMissing = true)
                    } else failure
                }
            }
        } finally {
            connection.disconnect()
        }
    }
    return invalidManifest()
}
