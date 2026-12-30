package com.chaners.guiyuan.update

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

private const val PREFS = "guiyuan_release_updates"
private const val AUTO = "automatic"
private const val LAST_ATTEMPT = "last_attempt"
private const val LAST_PROMPTED = "last_prompted"
// The manifest transport does not inherit an unrelated REST API rate-limit window.
private const val RETRY_AT = "manifest_retry_at"
private const val RETRY_STATUS = "manifest_retry_status"
private const val LEGACY_RETRY_AT = "retry_at"
private const val LEGACY_RETRY_STATUS = "retry_status"
private const val DEFAULT_RETRY_DELAY_MS = 60_000L
private const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

internal fun automaticCheckDue(enabled: Boolean, now: Long, previous: Long): Boolean =
    enabled && (previous <= 0L || now < previous || now - previous >= CHECK_INTERVAL_MS)

/** UI-owned state; the only persistent writer for release checking, never mirrored into the module. */
internal class ReleaseUpdateState(
    private val prefs: SharedPreferences,
    private val fetch: suspend () -> ReleaseCheck = ::fetchStableRelease,
    private val legacyFetch: suspend () -> ReleaseCheck = ::fetchLegacyRelease,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

    var automatic by mutableStateOf(prefs.getBoolean(AUTO, false))
        private set
    var checking by mutableStateOf(false)
        private set
    var autoNotice by mutableStateOf<ReleaseCheck.Success?>(null)
        private set
    var noticeVisible by mutableStateOf(false)
        private set
    var lastKnownRelease by mutableStateOf(readCachedReleaseNotes(prefs))
        private set

    fun setAutomaticEnabled(enabled: Boolean) {
        automatic = enabled
        prefs.edit().putBoolean(AUTO, enabled).apply()
        if (!enabled) dismissNotice()
    }

    fun dismissNotice() {
        noticeVisible = false
    }

    fun markNoticeShown(release: StableRelease): Boolean {
        if (prefs.getString(LAST_PROMPTED, null) == release.identity) return false
        prefs.edit().putString(LAST_PROMPTED, release.identity).apply()
        return true
    }

    suspend fun check(manual: Boolean): ReleaseCheck? {
        val now = clock()
        if (checking || (!manual && !automaticCheckDue(automatic, now, prefs.getLong(LAST_ATTEMPT, 0L)))) return null
        retryFailure(now, RETRY_AT, RETRY_STATUS)?.let { return if (manual) it else null }
        checking = true
        prefs.edit().putLong(LAST_ATTEMPT, now).apply()
        try {
            val checked = fetch()
            val legacy = checked is ReleaseCheck.Failed && checked.legacyManifestMissing
            if (legacy && !manual && !automatic) return null
            val blocked = if (legacy) retryFailure(clock(), LEGACY_RETRY_AT, LEGACY_RETRY_STATUS) else null
            if (blocked != null) return if (manual) blocked else null
            val response = if (legacy) legacyFetch() else checked
            val result = if (response is ReleaseCheck.Failed) {
                rememberFailure(response, if (legacy) LEGACY_RETRY_AT else RETRY_AT,
                    if (legacy) LEGACY_RETRY_STATUS else RETRY_STATUS)
            } else response
            if (!manual && !automatic) return null
            if (result is ReleaseCheck.Success) acceptSuccess(result, manual)
            return result
        } finally {
            checking = false
        }
    }

    private fun acceptSuccess(result: ReleaseCheck.Success, manual: Boolean) {
        val release = result.release
        prefs.edit().remove(RETRY_AT).remove(RETRY_STATUS).remove(LEGACY_RETRY_AT).remove(LEGACY_RETRY_STATUS).apply()
        lastKnownRelease = storeCachedReleaseNotes(prefs, release, clock(), result.history)
        val available = compareInstalledRelease(release) == ReleaseComparison.UpdateAvailable
        if (manual || !available) dismissNotice()
        if (manual && available) markNoticeShown(release)
        if (!manual && available && prefs.getString(LAST_PROMPTED, null) != release.identity) {
            autoNotice = result
            noticeVisible = true
        }
    }

    fun revokeCachedDownload(release: StableRelease) {
        val cached = lastKnownRelease ?: return
        if (cached.release.asset == null || cached.release.asset != release.asset) return
        lastKnownRelease = storeCachedReleaseNotes(prefs, cached.release.copy(asset = null), cached.checkedAtMillis, cached.history)
    }

    private fun retryFailure(now: Long, at: String, status: String): ReleaseCheck.Failed? {
        val blockedUntil = prefs.getLong(at, 0L)
        if (blockedUntil <= now) return null
        return ReleaseCheck.Failed(UpdateFailure.RateLimited, prefs.getInt(status, 0).takeIf { it == 403 || it == 429 }, blockedUntil)
    }

    private fun rememberFailure(failure: ReleaseCheck.Failed, at: String, status: String): ReleaseCheck.Failed {
        if (failure.reason != UpdateFailure.RateLimited) {
            prefs.edit().remove(at).remove(status).apply()
            // A definitive negative response revokes cached download authority, not the readable notes.
            if (failure.reason != UpdateFailure.Network) {
                lastKnownRelease?.let { revokeCachedDownload(it.release) }
            }
            return failure
        }
        val now = clock()
        val retryAt = failure.retryAtMillis?.takeIf { it > now } ?: (now + DEFAULT_RETRY_DELAY_MS)
        prefs.edit().putLong(at, retryAt).putInt(status, failure.httpStatus ?: 0).apply()
        return failure.copy(retryAtMillis = retryAt)
    }

}
