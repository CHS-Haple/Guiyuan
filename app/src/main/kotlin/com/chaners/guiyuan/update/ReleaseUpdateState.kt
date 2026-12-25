package com.chaners.guiyuan.update

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chaners.guiyuan.BuildConfig

private const val PREFS = "guiyuan_release_updates"
private const val AUTO = "automatic"
private const val LAST_ATTEMPT = "last_attempt"
private const val LAST_CHECK = "last_success"
private const val LAST_PROMPTED = "last_prompted"
private const val CACHED_TAG = "release_tag"
private const val CACHED_VERSION = "release_version"
private const val CACHED_BUILD = "release_build"
private const val CACHED_NOTES = "release_notes"
private const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

internal fun automaticCheckDue(enabled: Boolean, now: Long, previous: Long): Boolean =
    enabled && (previous <= 0L || now < previous || now - previous >= CHECK_INTERVAL_MS)

/** UI-owned state; the only persistent writer for release checking, never mirrored into the module. */
internal class ReleaseUpdateState(
    private val prefs: SharedPreferences,
    private val fetch: suspend () -> ReleaseCheck = ::fetchStableRelease,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

    var automatic by mutableStateOf(prefs.getBoolean(AUTO, false))
        private set
    var checking by mutableStateOf(false)
        private set
    var latest by mutableStateOf(readCachedRelease())
        private set
    var result by mutableStateOf<ReleaseCheck?>(latest?.let { ReleaseCheck.Success(it) })
        private set
    var lastChecked by mutableStateOf(prefs.getLong(LAST_CHECK, 0L))
        private set
    var autoNotice by mutableStateOf<StableRelease?>(null)
        private set
    var noticeVisible by mutableStateOf(false)
        private set

    fun setAutomaticEnabled(enabled: Boolean) {
        automatic = enabled
        prefs.edit().putBoolean(AUTO, enabled).apply()
        if (!enabled) dismissNotice()
    }

    fun dismissNotice() {
        noticeVisible = false
    }

    fun markNoticeShown(release: StableRelease) {
        prefs.edit().putString(LAST_PROMPTED, release.identity).apply()
    }

    suspend fun check(manual: Boolean) {
        val now = clock()
        if (checking || (!manual && !automaticCheckDue(automatic, now, prefs.getLong(LAST_ATTEMPT, 0L)))) return
        checking = true
        prefs.edit().putLong(LAST_ATTEMPT, now).apply()
        try {
            val checked = fetch()
            if (!manual && !automatic) return
            result = checked
            if (checked is ReleaseCheck.Success) {
                latest = checked.release
                lastChecked = clock()
                cacheRelease(checked.release)
                val available = comparison(checked.release) == ReleaseComparison.UpdateAvailable
                if (manual || !available) dismissNotice()
                if (manual && available) markNoticeShown(checked.release)
                if (!manual && available && prefs.getString(LAST_PROMPTED, null) != checked.release.identity) {
                    autoNotice = checked.release
                    noticeVisible = true
                }
            }
        } finally {
            checking = false
        }
    }

    private fun readCachedRelease(): StableRelease? {
        val tag = prefs.getString(CACHED_TAG, null) ?: return null
        val version = prefs.getString(CACHED_VERSION, null) ?: return null
        val build = prefs.getString(CACHED_BUILD, null)?.let { ReleaseBuild.parse(it) } ?: return null
        if (tag != "v$version" && tag != version) return null
        if (!validReleaseVersion(version)) return null
        return StableRelease(version, build, tag, prefs.getString(CACHED_NOTES, "").orEmpty())
    }

    private fun cacheRelease(release: StableRelease) {
        prefs.edit()
            .putLong(LAST_CHECK, lastChecked)
            .putString(CACHED_TAG, release.tag)
            .putString(CACHED_VERSION, release.version)
            .putString(CACHED_BUILD, release.build.toString())
            .putString(CACHED_NOTES, release.notes)
            .apply()
    }

    fun comparison(release: StableRelease): ReleaseComparison =
        compareRelease(BuildConfig.VERSION_NAME, BuildConfig.BUILD_ID, release)
}
