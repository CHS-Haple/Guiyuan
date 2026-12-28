package com.chaners.guiyuan.update

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONException
import org.json.JSONObject

private const val LEGACY_TAG = "v1.2.2"

// The existing v1.2.2 release deliberately will not receive a manifest.
internal fun legacyManifestMissing(uri: URI, status: Int): Boolean =
    status == HttpURLConnection.HTTP_NOT_FOUND && manifestTag(uri) == LEGACY_TAG

/** Temporary compatibility only while the deliberately unchanged v1.2.2 is latest. */
internal suspend fun fetchLegacyRelease(): ReleaseCheck = runInterruptible(Dispatchers.IO) {
    try {
        val endpoint = URI.create("https://api.github.com/repos/CHS-Haple/Guiyuan/releases/tags/$LEGACY_TAG")
        val connection = endpoint.toURL().openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "Guiyuan-UpdateCheck")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                releaseHttpFailure(connection)
            } else {
                val bytes = connection.inputStream.use { it.readNBytes(MAX_RELEASE_METADATA_BYTES + 1) }
                if (bytes.size > MAX_RELEASE_METADATA_BYTES) ReleaseCheck.Failed(UpdateFailure.InvalidRelease)
                else parseLegacyRelease(bytes.toString(Charsets.UTF_8))
            }
        } finally {
            connection.disconnect()
        }
    } catch (_: IOException) {
        ReleaseCheck.Failed(UpdateFailure.Network)
    }
}

internal fun parseLegacyRelease(json: String): ReleaseCheck = try {
    parseLegacyRelease(JSONObject(json))
} catch (_: JSONException) {
    ReleaseCheck.Failed(UpdateFailure.InvalidRelease)
}

private fun parseLegacyRelease(release: JSONObject): ReleaseCheck {
    if (release.getBoolean("draft") || release.getBoolean("prerelease")) {
        return ReleaseCheck.Failed(UpdateFailure.InvalidRelease)
    }
    val tag = release.getString("tag_name")
    val version = tag.removePrefix("v")
    if (tag != LEGACY_TAG || !validReleaseVersion(version)) return ReleaseCheck.Failed(UpdateFailure.InvalidRelease)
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
