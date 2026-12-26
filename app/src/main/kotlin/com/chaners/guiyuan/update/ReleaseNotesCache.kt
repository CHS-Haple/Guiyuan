package com.chaners.guiyuan.update

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

private const val CACHE_KEY = "last_release_notes"
// Shared wire keys in both cache schemas; preserve compatibility with persisted JSON.
private const val TAG_FIELD = "tag"
private const val NOTES_FIELD = "notes"
private const val CHECKED_AT_FIELD = "checkedAt"
private const val DOWNLOAD_CACHE_MAX_AGE_MS = 24L * 60 * 60 * 1000

/** Only a recent successful official response can authorize an explicitly requested cached download. */
internal data class CachedRelease(val release: StableRelease, val checkedAtMillis: Long) {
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
        CachedRelease(release.withVerifiedAsset(), json.optLong(CHECKED_AT_FIELD))
    }.getOrNull()
}

internal fun storeCachedReleaseNotes(prefs: SharedPreferences, release: StableRelease, checkedAtMillis: Long): CachedRelease {
    val cached = release.withVerifiedAsset()
    val json = JSONObject()
        .put("version", cached.version).put(TAG_FIELD, cached.tag)
        .put("build", cached.build.toString()).put(NOTES_FIELD, cached.notes).put(CHECKED_AT_FIELD, checkedAtMillis)
    cached.asset?.let { asset ->
        json.put("asset", JSONObject().put("name", asset.name).put("size", asset.size).put("sha256", asset.sha256))
    }
    prefs.edit().putString(CACHE_KEY, json.toString()).apply()
    return CachedRelease(cached, checkedAtMillis)
}

private const val HISTORY_CACHE_KEY = "release_history_notes"
private const val HISTORY_CACHE_MAX_AGE_MS = 24L * 60 * 60 * 1000
private const val HISTORY_CACHE_MAX_BYTES = 512 * 1024

/** Store only the requested historical notes, never download metadata. */
internal fun readCachedHistory(
    prefs: SharedPreferences,
    installed: String,
    latest: StableRelease,
    now: Long,
): List<HistoricalReleaseNote>? {
    val raw = prefs.getString(HISTORY_CACHE_KEY, null) ?: return null
    if (raw.length > HISTORY_CACHE_MAX_BYTES) return null
    return runCatching {
        val json = JSONObject(raw)
        val checked = json.getLong(CHECKED_AT_FIELD)
        if (json.getString("from") != installed || json.getString("target") != latest.identity ||
            checked <= 0L || now < checked || now - checked >= HISTORY_CACHE_MAX_AGE_MS) return null
        val array = json.getJSONArray("entries")
        val result = List(array.length()) { index ->
            val item = array.getJSONObject(index)
            HistoricalReleaseNote(item.getString(TAG_FIELD), item.getString(NOTES_FIELD))
        }
        if (result.any { compareReleaseVersions(it.version, installed) != 1 ||
                compareReleaseVersions(it.version, latest.version) != -1 || it.notes.isBlank() } ||
            result.zipWithNext().any { (newer, older) -> compareReleaseVersions(newer.version, older.version) != 1 }) return null
        result
    }.getOrNull()
}

internal fun storeCachedHistory(
    prefs: SharedPreferences,
    installed: String,
    latest: StableRelease,
    entries: List<HistoricalReleaseNote>,
    now: Long,
) {
    val array = JSONArray()
    entries.forEach { array.put(JSONObject().put(TAG_FIELD, it.tag).put(NOTES_FIELD, it.notes)) }
    val raw = JSONObject().put("from", installed).put("target", latest.identity)
        .put(CHECKED_AT_FIELD, now).put("entries", array).toString()
    if (raw.toByteArray(Charsets.UTF_8).size <= HISTORY_CACHE_MAX_BYTES) {
        prefs.edit().putString(HISTORY_CACHE_KEY, raw).apply()
    }
}
