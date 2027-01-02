package com.chaners.guiyuan.update

import android.app.Application
import android.content.Context
import com.chaners.guiyuan.BuildConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class ReleaseUpdateStateTest {
    private val prefs get() = RuntimeEnvironment.getApplication()
        .getSharedPreferences("release_update_test", Context.MODE_PRIVATE)

    private val latest = StableRelease(
        BuildConfig.VERSION_NAME,
        ReleaseBuild.parse(BuildConfig.BUILD_ID)!!.let { ReleaseBuild(it.date, it.sequence + 1) },
        "v${BuildConfig.VERSION_NAME}",
        "Public notes",
    )
    private val legacyRetryAt = "retry_at"
    private val legacyRetryStatus = "retry_status"
    private val day = 24L * 60 * 60 * 1000

    private fun StableRelease.withOfficialAsset(size: Long, hashDigit: Char): StableRelease =
        copy(asset = requireNotNull(ReleaseAsset.verified(assetName, size, "sha256:" + hashDigit.toString().repeat(64))))

    @Test
    fun rateLimitKeepsPresentationCacheAndSuppressesRequestsUntilDeadline() = runBlocking {
        prefs.edit().clear().commit()
        var now = day
        var requests = 0
        val official = latest.withOfficialAsset(10L, 'a')
        val state = ReleaseUpdateState(prefs, {
            requests++
            if (requests == 1) ReleaseCheck.Success(official)
            else ReleaseCheck.Failed(UpdateFailure.RateLimited, 403, now + 120_000L)
        }) { now }
        assertEquals(ReleaseCheck.Success(official), state.check(manual = true))
        assertEquals(official.notes, state.lastKnownRelease?.release?.notes)
        assertEquals(official.downloadUrl(), state.lastKnownRelease?.release?.downloadUrl())
        val limited = state.check(manual = true) as ReleaseCheck.Failed
        assertEquals(now + 120_000L, limited.retryAtMillis)
        val reopened = ReleaseUpdateState(prefs, { requests++; ReleaseCheck.Success(official) }) { now }
        assertEquals(official.notes, reopened.lastKnownRelease?.release?.notes)
        assertEquals(official.asset, reopened.lastKnownRelease?.release?.asset)
        val blocked = reopened.check(manual = true) as ReleaseCheck.Failed
        assertEquals(limited.retryAtMillis, blocked.retryAtMillis)
        assertEquals(403, blocked.httpStatus)
        assertEquals(2, requests)
        assertEquals(official, reopened.lastKnownRelease?.downloadCandidate(blocked, now))
        assertNull(reopened.lastKnownRelease?.downloadCandidate(blocked, now + day + 1))
        assertNull(reopened.lastKnownRelease?.downloadCandidate(blocked, now - 1))
        assertNull(reopened.lastKnownRelease?.downloadCandidate(ReleaseCheck.Failed(UpdateFailure.AccessDenied), now))
        now += 120_000L
        assertEquals(ReleaseCheck.Success(official), reopened.check(manual = true))
        assertEquals(3, requests)
    }

    @Test
    fun definitiveFailureRevokesCacheAuthorityAndLegacyCacheRemainsNotesOnly() = runBlocking {
        prefs.edit().clear().commit()
        val official = latest.withOfficialAsset(10L, 'b')
        val temporary = ReleaseCheck.Failed(UpdateFailure.Network)
        val fresh = ReleaseUpdateState(prefs, { ReleaseCheck.Success(official) }) { day }
        fresh.check(manual = true)
        assertEquals(official, fresh.lastKnownRelease?.downloadCandidate(temporary, day))
        assertNull(fresh.lastKnownRelease?.downloadCandidate(null, day))
        val missing = ReleaseUpdateState(prefs, { ReleaseCheck.Failed(UpdateFailure.NoRelease, 404) }) { day }
        missing.check(manual = true)
        val reopened = ReleaseUpdateState(prefs, { temporary }) { day }
        assertEquals(official.notes, reopened.lastKnownRelease?.release?.notes)
        assertNull(reopened.lastKnownRelease?.downloadCandidate(temporary, day))
        fresh.check(manual = true)
        fresh.revokeCachedDownload(official)
        assertNull(fresh.lastKnownRelease?.downloadCandidate(temporary, day))
        prefs.edit().putString("last_release_notes", org.json.JSONObject()
            .put("version", latest.version).put("tag", latest.tag).put("build", latest.build.toString())
            .put("notes", latest.notes).toString()).commit()
        val legacy = readCachedReleaseNotes(prefs)
        assertEquals(latest.notes, legacy?.release?.notes)
        assertNull(legacy?.downloadCandidate(temporary, day))
    }

    @Test
    fun rateLimitWithoutRetryHeaderUsesBoundedLocalWait() = runBlocking {
        prefs.edit().clear().commit()
        var now = day
        var requests = 0
        val state = ReleaseUpdateState(prefs, {
            requests++
            ReleaseCheck.Failed(UpdateFailure.RateLimited, 403)
        }) { now }
        val limited = state.check(manual = true) as ReleaseCheck.Failed
        assertEquals(now + 60_000L, limited.retryAtMillis)
        now += 59_000L
        state.check(manual = true)
        assertEquals(1, requests)
        now += 1_000L
        state.check(manual = true)
        assertEquals(2, requests)
    }
    @Test
    fun manifestHistoryIsCachedWithLatestAuthorityWithoutAnotherRequest() = runBlocking {
        prefs.edit().clear().commit()
        var requests = 0
        val official = latest.copy(version = "1.2.1", tag = "v1.2.1").withOfficialAsset(9L, 'a')
        val history = listOf(HistoricalReleaseNote("v1.2.0", "earlier"), HistoricalReleaseNote("v1.1.0", "installed"))
        val result = ReleaseCheck.Success(official, history)
        val state = ReleaseUpdateState(prefs, { requests++; result }) { day }
        assertEquals(result, state.check(manual = true))
        assertEquals(1, requests)
        assertEquals(history, state.lastKnownRelease?.history)
        val network = ReleaseCheck.Failed(UpdateFailure.Network)
        val reopened = ReleaseUpdateState(prefs, { requests++; network }) { day }
        assertEquals(history, reopened.lastKnownRelease?.history)
        assertEquals(official, reopened.lastKnownRelease?.downloadCandidate(network, day))
        assertEquals(1, requests)
        reopened.revokeCachedDownload(official)
        assertEquals(history, reopened.lastKnownRelease?.history)
        assertNull(reopened.lastKnownRelease?.downloadCandidate(network, day))
        assertEquals(1, requests)
    }

    @Test
    fun oldApiRateLimitDoesNotBlockTheStaticManifestTransport() = runBlocking {
        prefs.edit().clear().putLong(legacyRetryAt, day + 120_000L).putInt(legacyRetryStatus, 403).commit()
        var calls = 0
        val result = ReleaseCheck.Success(latest)
        val state = ReleaseUpdateState(prefs, { calls++; result }) { day }
        assertEquals(result, state.check(manual = true))
        assertEquals(1, calls)
    }

    @Test
    fun failuresReturnWithoutAnotherRequest() = runBlocking {
        prefs.edit().clear().commit()
        var calls = 0
        val failures = listOf(
            ReleaseCheck.Failed(UpdateFailure.NoRelease, 404),
            ReleaseCheck.Failed(UpdateFailure.AccessDenied, 403),
            ReleaseCheck.Failed(UpdateFailure.Network),
        )
        for (failure in failures) {
            val state = ReleaseUpdateState(prefs, { calls++; failure }) { day }
            assertEquals(failure, state.check(manual = true))
            assertFalse(state.checking)
        }
        assertEquals(failures.size, calls)
    }

}
