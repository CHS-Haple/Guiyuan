package com.chaners.guiyuan.update

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

private const val CACHE_KEY = "last_release_notes"
// Preserve the released cache field names.
private const val TAG_FIELD = "tag"
private const val NOTES_FIELD = "notes"
private const val CHECKED_AT_FIELD = "checkedAt"
private const val DOWNLOAD_CACHE_MAX_AGE_MS = 24L * 60 * 60 * 1000

/** Only a recent successful official response can authorize an explicitly requested cached download. */
internal data class CachedRelease(
    val release: StableRelease,
    val checkedAtMillis: Long,
    val history: List<HistoricalReleaseNote>? = null,
) {
    fun downloadCandidate(failure: ReleaseCheck.Failed?, now: Long): StableRelease? = release.takeIf {
        (failure?.reason == UpdateFailure.RateLimited || failure?.reason == UpdateFailure.Network) &&
            checkedAtMillis > 0 && now >= checkedAtMillis && now - checkedAtMillis <= DOWNLOAD_CACHE_MAX_AGE_MS &&
            it.downloadUrl() != null
    }
}

private fun StableRelease.withVerifiedAsset(): StableRelease =
    takeIf { it.downloadUrl() != null } ?: copy(asset = null)

internal fun readCachedReleaseNotes(prefs: SharedPreferences): CachedRelease? {
    val raw = prefs.getString(CACHE_KEY, null) ?: return null
    return runCatching {
        val json = JSONObject(raw)
        val version = json.getString("version")
        val tag = json.getString(TAG_FIELD)
        if (!validReleaseVersion(version) || (tag != "v$version" && tag != version)) return null
        val build = ReleaseBuild.parse(json.getString("build")) ?: return null
        val asset = json.optJSONObject("asset")?.let {
            ReleaseAsset.verified(it.optString("name"), it.optLong("size"), "sha256:" + it.optString("sha256"))
        }
        val release = StableRelease(version, build, tag, json.getString(NOTES_FIELD), asset)
        CachedRelease(
            release.withVerifiedAsset(), json.optLong(CHECKED_AT_FIELD),
            parseManifestHistory(json.optJSONArray("history"), version),
        )
    }.getOrNull()
}

internal fun storeCachedReleaseNotes(
    prefs: SharedPreferences,
    release: StableRelease,
    checkedAtMillis: Long,
    history: List<HistoricalReleaseNote>? = null,
): CachedRelease {
    val cached = release.withVerifiedAsset()
    val json = JSONObject()
        .put("version", cached.version).put(TAG_FIELD, cached.tag)
        .put("build", cached.build.toString()).put(NOTES_FIELD, cached.notes).put(CHECKED_AT_FIELD, checkedAtMillis)
    cached.asset?.let { asset ->
        json.put("asset", JSONObject().put("name", asset.name).put("size", asset.size).put("sha256", asset.sha256))
    }
    history?.let { entries ->
        val array = JSONArray()
        entries.forEach { array.put(JSONObject().put(TAG_FIELD, it.tag).put(NOTES_FIELD, it.notes)) }
        json.put("history", array)
    }
    val editor = prefs.edit().putString(CACHE_KEY, json.toString())
    if (history != null) editor.remove("release_history_notes") // Retire the old per-range cache.
    editor.apply()
    return CachedRelease(cached, checkedAtMillis, history)
}
