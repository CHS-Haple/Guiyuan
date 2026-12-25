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
    private val day = 24L * 60 * 60 * 1000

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
        val official = latest.copy(asset = ReleaseAsset.verified(latest.assetName, 10L, "sha256:" + "a".repeat(64)))
        val state = ReleaseUpdateState(prefs, {
            requests++
            if (requests == 1) ReleaseCheck.Success(official)
            else ReleaseCheck.Failed(UpdateFailure.RateLimited, 403, now + 120_000L)
        }) { now }
        assertEquals(ReleaseCheck.Success(official), state.check(manual = true))
        assertEquals(official.notes, state.lastKnownRelease?.notes)
        assertNull(state.lastKnownRelease?.downloadUrl())
        val limited = state.check(manual = true) as ReleaseCheck.Failed
        assertEquals(now + 120_000L, limited.retryAtMillis)
        val reopened = ReleaseUpdateState(prefs, { requests++; ReleaseCheck.Success(official) }) { now }
        assertEquals(official.notes, reopened.lastKnownRelease?.notes)
        assertNull(reopened.lastKnownRelease?.asset)
        val blocked = reopened.check(manual = true) as ReleaseCheck.Failed
        assertEquals(limited.retryAtMillis, blocked.retryAtMillis)
        assertNull(blocked.httpStatus)
        assertEquals(2, requests)
        now += 120_000L
        assertEquals(ReleaseCheck.Success(official), reopened.check(manual = true))
        assertEquals(3, requests)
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
}
