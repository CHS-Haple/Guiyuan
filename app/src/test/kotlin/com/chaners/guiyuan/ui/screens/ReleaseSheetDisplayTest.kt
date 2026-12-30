package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.BuildConfig
import com.chaners.guiyuan.update.CachedRelease
import com.chaners.guiyuan.update.HistoricalReleaseNote
import com.chaners.guiyuan.update.ReleaseAsset
import com.chaners.guiyuan.update.ReleaseBuild
import com.chaners.guiyuan.update.ReleaseCheck
import com.chaners.guiyuan.update.StableRelease
import com.chaners.guiyuan.update.UpdateFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseSheetDisplayTest {
    private val now = 100_000L
    private val latest = StableRelease(
        BuildConfig.VERSION_NAME,
        ReleaseBuild.parse(BuildConfig.BUILD_ID)!!.let { ReleaseBuild(it.date, it.sequence + 1) },
        "v${BuildConfig.VERSION_NAME}",
        "Official notes",
    ).let { it.copy(asset = ReleaseAsset.verified(it.assetName, 10, "sha256:" + "a".repeat(64))) }
    private val history = listOf(HistoricalReleaseNote("v1.0.0", "Earlier notes"))
    private val cache = CachedRelease(latest, now, history)

    @Test
    fun checkingHidesCachedReleaseHistoryAndDownload() {
        val display = ReleaseSheetDisplay(null, cache)
        assertNull(display.release)
        assertFalse(display.cached)
        assertNull(display.history)
        assertNull(display.downloadCandidate(now))
    }

    @Test
    fun successUsesOnlyCurrentResponseEvenWithoutHistory() {
        val fresh = latest.copy(notes = "Fresh notes")
        val display = ReleaseSheetDisplay(ReleaseCheck.Success(fresh), cache)
        assertEquals(fresh, display.release)
        assertFalse(display.cached)
        assertNull(display.history)
        assertEquals(fresh, display.downloadCandidate(now))
        val freshHistory = listOf(HistoricalReleaseNote("v1.1.0", "New history"))
        assertEquals(freshHistory, ReleaseSheetDisplay(ReleaseCheck.Success(fresh, freshHistory), cache).history)
    }

    @Test
    fun failureRestoresNotesWithoutRelaxingDownloadAuthority() {
        val network = ReleaseSheetDisplay(ReleaseCheck.Failed(UpdateFailure.Network), cache)
        assertEquals(latest, network.release)
        assertTrue(network.cached)
        assertEquals(history, network.history)
        assertEquals(latest, network.downloadCandidate(now))
        assertNull(network.downloadCandidate(now + 24L * 60 * 60 * 1000 + 1))

        val denied = ReleaseSheetDisplay(ReleaseCheck.Failed(UpdateFailure.AccessDenied), cache)
        assertEquals(latest, denied.release)
        assertTrue(denied.cached)
        assertNull(denied.downloadCandidate(now))

        val noCache = ReleaseSheetDisplay(ReleaseCheck.Failed(UpdateFailure.NoRelease), null)
        assertNull(noCache.release)
        assertFalse(noCache.cached)
        assertNull(noCache.history)
        assertNull(noCache.downloadCandidate(now))
    }
}
