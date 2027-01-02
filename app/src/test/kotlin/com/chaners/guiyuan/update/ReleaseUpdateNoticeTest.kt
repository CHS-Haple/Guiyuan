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
class ReleaseUpdateNoticeTest {
    private val prefs get() = RuntimeEnvironment.getApplication()
        .getSharedPreferences("release_update_notice_test", Context.MODE_PRIVATE)

    private val latest = StableRelease(
        BuildConfig.VERSION_NAME,
        ReleaseBuild.parse(BuildConfig.BUILD_ID)!!.let { ReleaseBuild(it.date, it.sequence + 1) },
        "v${BuildConfig.VERSION_NAME}",
        "Public notes",
    )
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
}
