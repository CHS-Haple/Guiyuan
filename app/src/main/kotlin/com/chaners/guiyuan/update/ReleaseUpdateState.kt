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
private const val RETRY_AT = "retry_at"
private const val RETRY_STATUS = "retry_status"
private const val DEFAULT_RETRY_DELAY_MS = 60_000L
private const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

internal fun automaticCheckDue(enabled: Boolean, now: Long, previous: Long): Boolean =
    enabled && (previous <= 0L || now < previous || now - previous >= CHECK_INTERVAL_MS)

/** UI-owned state; the only persistent writer for release checking, never mirrored into the module. */
internal class ReleaseUpdateState(
    private val prefs: SharedPreferences,
    private val fetch: suspend () -> ReleaseCheck = ::fetchStableRelease,
    private val historyFetch: suspend () -> ReleaseHistoryFetch = ::fetchReleaseHistory,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

    var automatic by mutableStateOf(prefs.getBoolean(AUTO, false))
        private set
    var checking by mutableStateOf(false)
        private set
    var autoNotice by mutableStateOf<StableRelease?>(null)
        private set
    var noticeVisible by mutableStateOf(false)
        private set
    var lastKnownRelease by mutableStateOf(readCachedReleaseNotes(prefs))
        private set

    private var lastHistoryAttempt: Pair<String, Long>? = null

    /** Article-only lookup; does not change release comparison, cached asset or notice ownership. */
    suspend fun historyNotes(installed: String, release: StableRelease, allowNetwork: Boolean): List<HistoricalReleaseNote>? {
        if (!needsReleaseHistory(installed, release.version)) return null
        val now = clock()
        readCachedHistory(prefs, installed, release, now)?.let { return it }
        if (!allowNetwork || prefs.getLong(RETRY_AT, 0L) > now) return null
        val request = "$installed/${release.identity}"
        if (lastHistoryAttempt?.let { (key, time) -> key == request && now >= time && now - time < DEFAULT_RETRY_DELAY_MS } == true) return null
        lastHistoryAttempt = request to now
        return when (val result = historyFetch()) {
            is ReleaseHistoryFetch.Success -> {
                val entries = selectIntermediateReleaseNotes(installed, release, result.entries) ?: return null
                storeCachedHistory(prefs, installed, release, entries, clock())
                entries
            }
            is ReleaseHistoryFetch.Failed -> {
                // Shared API limit only; a history error must never revoke a valid latest APK.
                if (result.failure.reason == UpdateFailure.RateLimited) rememberFailure(result.failure)
                null
            }
        }
    }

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
        val blockedUntil = prefs.getLong(RETRY_AT, 0L)
        if (blockedUntil > now) {
            return if (manual) ReleaseCheck.Failed(UpdateFailure.RateLimited, prefs.getInt(RETRY_STATUS, 0).takeIf { it == 403 || it == 429 }, blockedUntil) else null
        }
        checking = true
        prefs.edit().putLong(LAST_ATTEMPT, now).apply()
        try {
            val checked = fetch()
            val result = if (checked is ReleaseCheck.Failed) rememberFailure(checked) else checked
            if (!manual && !automatic) return null
            if (result is ReleaseCheck.Success) acceptSuccess(result.release, manual)
            return result
        } finally {
            checking = false
        }
    }

    private fun acceptSuccess(release: StableRelease, manual: Boolean) {
        prefs.edit().remove(RETRY_AT).remove(RETRY_STATUS).apply()
        lastKnownRelease = storeCachedReleaseNotes(prefs, release, clock())
        val available = compareInstalledRelease(release) == ReleaseComparison.UpdateAvailable
        if (manual || !available) dismissNotice()
        if (manual && available) markNoticeShown(release)
        if (!manual && available && prefs.getString(LAST_PROMPTED, null) != release.identity) {
            autoNotice = release
            noticeVisible = true
        }
    }

    fun revokeCachedDownload(release: StableRelease) {
        val cached = lastKnownRelease ?: return
        if (cached.release.asset == null || cached.release.asset != release.asset) return
        lastKnownRelease = storeCachedReleaseNotes(prefs, cached.release.copy(asset = null), cached.checkedAtMillis)
    }

    private fun rememberFailure(failure: ReleaseCheck.Failed): ReleaseCheck.Failed {
        if (failure.reason != UpdateFailure.RateLimited) {
            prefs.edit().remove(RETRY_AT).remove(RETRY_STATUS).apply()
            // A definitive negative response revokes cached download authority, not the readable notes.
            if (failure.reason != UpdateFailure.Network) {
                lastKnownRelease?.let { revokeCachedDownload(it.release) }
            }
            return failure
        }
        val now = clock()
        val retryAt = failure.retryAtMillis?.takeIf { it > now } ?: (now + DEFAULT_RETRY_DELAY_MS)
        prefs.edit().putLong(RETRY_AT, retryAt).putInt(RETRY_STATUS, failure.httpStatus ?: 0).apply()
        return failure.copy(retryAtMillis = retryAt)
    }

}
