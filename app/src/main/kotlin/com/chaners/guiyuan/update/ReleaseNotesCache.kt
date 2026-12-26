package com.chaners.guiyuan.update

import android.content.SharedPreferences
import org.json.JSONObject

private const val CACHE_KEY = "last_release_notes"
private const val DOWNLOAD_CACHE_MAX_AGE_MS = 24L * 60 * 60 * 1000

/** Only a recent successful official response can authorize an explicitly requested cached download. */
internal data class CachedRelease(val release: StableRelease, val checkedAtMillis: Long) {
    fun downloadCandidate(failure: ReleaseCheck.Failed?, now: Long): StableRelease? = release.takeIf {
        (failure?.reason == UpdateFailure.RateLimited || failure?.reason == UpdateFailure.Network) &&
            checkedAtMillis > 0 && now >= checkedAtMillis && now - checkedAtMillis <= DOWNLOAD_CACHE_MAX_AGE_MS &&
            it.downloadUrl() != null
    }
}

internal fun readCachedReleaseNotes(prefs: SharedPreferences): CachedRelease? {
    val raw = prefs.getString(CACHE_KEY, null) ?: return null
    return runCatching {
        val json = JSONObject(raw)
        val version = json.getString("version")
        val tag = json.getString("tag")
        if (!validReleaseVersion(version) || (tag != "v$version" && tag != version)) return null
        val build = ReleaseBuild.parse(json.getString("build")) ?: return null
        val asset = json.optJSONObject("asset")?.let {
            ReleaseAsset.verified(it.optString("name"), it.optLong("size"), "sha256:" + it.optString("sha256"))
        }
        val release = StableRelease(version, build, tag, json.getString("notes"), asset)
        CachedRelease(release.takeIf { it.downloadUrl() != null } ?: release.copy(asset = null), json.optLong("checkedAt"))
    }.getOrNull()
}

internal fun storeCachedReleaseNotes(prefs: SharedPreferences, release: StableRelease, checkedAtMillis: Long): CachedRelease {
    val cached = release.takeIf { it.downloadUrl() != null } ?: release.copy(asset = null)
    val json = JSONObject()
        .put("version", cached.version).put("tag", cached.tag)
        .put("build", cached.build.toString()).put("notes", cached.notes).put("checkedAt", checkedAtMillis)
    cached.asset?.let { asset ->
        json.put("asset", JSONObject().put("name", asset.name).put("size", asset.size).put("sha256", asset.sha256))
    }
    prefs.edit().putString(CACHE_KEY, json.toString()).apply()
    return CachedRelease(cached, checkedAtMillis)
}
