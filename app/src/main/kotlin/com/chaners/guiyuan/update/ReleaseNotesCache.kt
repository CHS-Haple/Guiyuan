package com.chaners.guiyuan.update

import android.content.SharedPreferences
import org.json.JSONObject

private const val CACHE_KEY = "last_release_notes"

/** Cached public notes are presentation-only; no asset or install authority survives here. */
internal fun readCachedReleaseNotes(prefs: SharedPreferences): StableRelease? {
    val raw = prefs.getString(CACHE_KEY, null) ?: return null
    return runCatching {
        val json = JSONObject(raw)
        val version = json.getString("version")
        val tag = json.getString("tag")
        if (!validReleaseVersion(version) || (tag != "v$version" && tag != version)) return null
        val build = ReleaseBuild.parse(json.getString("build")) ?: return null
        StableRelease(version, build, tag, json.getString("notes"))
    }.getOrNull()
}

internal fun storeCachedReleaseNotes(prefs: SharedPreferences, release: StableRelease): StableRelease {
    val cached = release.copy(asset = null)
    val encoded = JSONObject()
        .put("version", cached.version).put("tag", cached.tag)
        .put("build", cached.build.toString()).put("notes", cached.notes).toString()
    prefs.edit().putString(CACHE_KEY, encoded).apply()
    return cached
}
