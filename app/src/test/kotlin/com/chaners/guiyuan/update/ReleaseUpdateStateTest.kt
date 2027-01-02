package com.chaners.guiyuan.update

import android.app.Application
import android.content.Context
import com.chaners.guiyuan.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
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
    fun automaticOptInThrottleAndNoticeDeduplication() = runBlocking {
        prefs.edit().clear().commit()
        var now = day
        var requests = 0
        val fetch: suspend () -> ReleaseCheck = { requests++; ReleaseCheck.Success(latest) }
        val state = ReleaseUpdateState(prefs, fetch) { now }
        assertFalse(state.automatic)
        state.check(manual = false)
        assertEquals(0, requests)
        state.setAutomaticEnabled(true)
        state.check(manual = false)
        assertEquals(1, requests)
        assertTrue(state.noticeVisible)
        assertTrue(state.markNoticeShown(latest))
        assertFalse(state.markNoticeShown(latest))
        state.dismissNotice()
        state.check(manual = false)
        assertEquals(1, requests)
        now += day
        val reopened = ReleaseUpdateState(prefs, fetch) { now }
        assertTrue(reopened.automatic)
        reopened.check(manual = false)
        assertEquals(2, requests)
        assertFalse(reopened.noticeVisible)
        reopened.setAutomaticEnabled(false)
        now += day
        reopened.check(manual = false)
        assertEquals(2, requests)
        reopened.check(manual = true)
        assertEquals(3, requests)
        assertFalse(reopened.noticeVisible)
    }

    @Test
    fun manualRecheckRetiresPendingAutomaticNoticeBeforeDefinitiveFailure() = runBlocking {
        prefs.edit().clear().commit()
        val official = latest.withOfficialAsset(10L, 'a')
        val entered = CompletableDeferred<Unit>()
        val response = CompletableDeferred<ReleaseCheck>()
        var requests = 0
        val state = ReleaseUpdateState(prefs, {
            if (++requests == 1) ReleaseCheck.Success(official)
            else {
                entered.complete(Unit)
                response.await()
            }
        }) { day }
        state.setAutomaticEnabled(true)
        state.check(manual = false)
        assertTrue(state.noticeVisible)

        val failure = ReleaseCheck.Failed(UpdateFailure.NoRelease, 404)
        val job = launch { assertEquals(failure, state.check(manual = true)) }
        entered.await()
        assertTrue(state.checking)
        assertFalse(state.noticeVisible)
        response.complete(failure)
        job.join()
        assertFalse(state.noticeVisible)
        assertEquals(official.notes, state.lastKnownRelease?.release?.notes)
        assertNull(state.lastKnownRelease?.release?.downloadUrl())
    }

    @Test
    fun dueAutomaticRecheckRetiresOldNoticeAndPublishesOnlyFreshSuccess() = runBlocking {
        prefs.edit().clear().commit()
        var now = day
        val next = latest.copy(build = latest.build.copy(sequence = latest.build.sequence + 1))
        val entered = CompletableDeferred<Unit>()
        val response = CompletableDeferred<ReleaseCheck>()
        var requests = 0
        val state = ReleaseUpdateState(prefs, {
            if (++requests == 1) ReleaseCheck.Success(latest)
            else {
                entered.complete(Unit)
                response.await()
            }
        }) { now }
        state.setAutomaticEnabled(true)
        state.check(manual = false)
        assertTrue(state.noticeVisible)
        // A throttled check does not retire the still-current notice.
        assertNull(state.check(manual = false))
        assertTrue(state.noticeVisible)

        now += day
        val job = launch { state.check(manual = false) }
        entered.await()
        assertFalse(state.noticeVisible)
        response.complete(ReleaseCheck.Success(next))
        job.join()
        assertTrue(state.noticeVisible)
        assertEquals(next, state.autoNotice?.release)
    }

    @Test
    fun disablesAutomaticResultWhileRequestIsInFlightAndReturnsManualResults() = runBlocking {
        prefs.edit().clear().commit()
        val entered = CompletableDeferred<Unit>()
        val result = CompletableDeferred<ReleaseCheck>()
        val state = ReleaseUpdateState(prefs, { entered.complete(Unit); result.await() }) { day }
        state.setAutomaticEnabled(true)
        val job = launch { assertNull(state.check(manual = false)) }
        entered.await()
        assertTrue(state.checking)
        state.setAutomaticEnabled(false)
        result.complete(ReleaseCheck.Success(latest))
        job.join()
        assertFalse(state.checking)
        assertFalse(state.noticeVisible)
        val manual = ReleaseUpdateState(prefs, { ReleaseCheck.Success(latest) }) { day }
        assertEquals(ReleaseCheck.Success(latest), manual.check(manual = true))
        val failed = ReleaseUpdateState(prefs, { ReleaseCheck.Failed(UpdateFailure.Network) }) { day }
        assertEquals(ReleaseCheck.Failed(UpdateFailure.Network), failed.check(manual = true))
    }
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
