package com.chaners.guiyuan.update

import com.chaners.guiyuan.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ReleaseDownloadTest {
    @Test
    fun progressUsesTransferredBytesAndUnknownTotalRemainsIndeterminate() {
        val progress = DownloadProgress(DownloadPhase.Running, 6840, 10000)
        assertEquals(68, progress.percent)
        assertEquals(0.684f, progress.fraction!!, 0.00001f)
        assertNull(DownloadProgress(DownloadPhase.Pending).fraction)
        assertEquals(100, DownloadProgress(DownloadPhase.Running, 120, 100).percent)
    }

    @Test
    fun missingSamplesDoNotChangeKnownProgressButRealRestartsAreVisible() {
        val initial = DownloadProgress(DownloadPhase.Pending, total = 10000)
        val running = transferProgress(DownloadPhase.Running, 2600, 10000, initial)
        assertEquals(26, running.percent)
        val paused = transferProgress(DownloadPhase.Paused, -1, 10000, running)
        assertEquals(26, paused.percent)
        assertEquals(5, transferProgress(DownloadPhase.Running, 500, 10000, paused).percent)
        assertEquals(100, DownloadProgress(DownloadPhase.Verifying, 10000, 10000).percent)
    }

    @Test
    fun redownloadUsesOfficialNameUnlessARealFileOccupiesIt() {
        val name = "Guiyuan-1.2.1-HyperOS-20261226-2102-release.apk"
        val canonical = "Guiyuan/$name"
        val firstDuplicate = "Guiyuan/${name.removeSuffix(".apk")} (1).apk"
        val secondDuplicate = "Guiyuan/${name.removeSuffix(".apk")} (2).apk"
        assertEquals(canonical, chooseDownloadDestination(name) { false })
        assertEquals(firstDuplicate, chooseDownloadDestination(name) { it == canonical })
        assertEquals(secondDuplicate, chooseDownloadDestination(name) { it == canonical || it == firstDuplicate })
        assertEquals(canonical, chooseDownloadDestination(name) { it == firstDuplicate })
        assertTrue(validDownloadDestination(canonical, name))
        assertTrue(validDownloadDestination(firstDuplicate, name))
        assertTrue(validDownloadDestination("Guiyuan/00000000-0000-4000-8000-000000000001-$name", name))
        assertFalse(validDownloadDestination("Guiyuan/../$name", name))
        assertFalse(validDownloadDestination("Guiyuan/${name.removeSuffix(".apk")} (0).apk", name))
        assertFalse(validDownloadDestination("Guiyuan/other.apk", name))
    }

    @Test
    fun onlyFailureStatesPermitRetry() {
        assertFalse(DownloadPhase.Missing.canRetry)
        assertTrue(DownloadPhase.Unreadable.canRetry)
        assertTrue(DownloadPhase.VerificationFailed.canRetry)
        assertTrue(DownloadPhase.Failed.canRetry)
        assertFalse(DownloadPhase.Ready.canRetry)
        assertFalse(DownloadPhase.Verifying.canRetry)
        assertFalse(DownloadPhase.Running.canRetry)
        assertFalse(DownloadPhase.StatusUnknown.canRetry)
        assertFalse(DownloadPhase.StatusUnknown.canCancel)
    }

    @Test
    fun failedDownloadNeedsAuthorizedReleaseButOwnedActionsRemain() {
        for (failure in listOf(DownloadPhase.Failed, DownloadPhase.VerificationFailed, DownloadPhase.Unreadable)) {
            assertEquals(DownloadPhase.Idle, downloadActionPhase(failure, hasActive = true, matchesDownloadCandidate = false))
            assertEquals(failure, downloadActionPhase(failure, hasActive = true, matchesDownloadCandidate = true))
        }
        assertEquals(DownloadPhase.Running, downloadActionPhase(DownloadPhase.Running, true, false))
        assertEquals(DownloadPhase.Ready, downloadActionPhase(DownloadPhase.Ready, true, false))
        assertEquals(DownloadPhase.StatusUnknown, downloadActionPhase(DownloadPhase.StatusUnknown, true, false))
        assertEquals(DownloadPhase.Idle, downloadActionPhase(DownloadPhase.StatusUnknown, false, true))
        assertEquals(DownloadPhase.Idle, downloadActionPhase(DownloadPhase.Ready, false, true))
        assertEquals(DownloadPhase.AssetUnavailable, downloadActionPhase(DownloadPhase.AssetUnavailable, true, true))
        assertTrue(assetUnavailableHttpStatus(404))
        assertTrue(assetUnavailableHttpStatus(410))
        assertTrue(assetUnavailableHttpStatus(403))
        assertFalse(assetUnavailableHttpStatus(503))
    }

    @Test
    fun missingApkOffersDownloadAndInstallErrorsAreDistinct() {
        assertEquals(DownloadPhase.Idle, downloadActionPhase(DownloadPhase.Missing, true, true))
        assertEquals(DownloadPhase.Idle, downloadActionPhase(DownloadPhase.Missing, false, true))
        assertEquals(R.string.update_download_missing, DownloadPhase.Missing.installValidationMessage())
        assertEquals(R.string.update_download_unreadable, DownloadPhase.Unreadable.installValidationMessage())
        assertEquals(R.string.update_verification_failed, DownloadPhase.VerificationFailed.installValidationMessage())
        assertNull(DownloadPhase.Ready.installValidationMessage())
        assertNull(DownloadPhase.Failed.installValidationMessage())
    }

    @Test
    fun replacingVerifiedSnapshotDoesNotTruncateAnOpenInstallerSource() {
        val directory = Files.createTempDirectory("release-snapshot").toFile()
        try {
            val published = File(directory, "install.apk")
            val staged = File(directory, "verified.pending.apk")
            val original = ByteArray(6_396_214) { 7 }
            val replacement = ByteArray(original.size) { 9 }
            published.writeBytes(original)
            published.inputStream().use { installer ->
                val prefix = installer.readNBytes(6 * 1024 * 1024)
                assertEquals(6 * 1024 * 1024, prefix.size)
                staged.writeBytes(replacement)
                publishInstallSnapshot(staged, published)
                val tail = installer.readBytes()
                assertEquals(original.size - prefix.size, tail.size)
                assertTrue(tail.all { it == 7.toByte() })
            }
            assertTrue(published.readBytes().contentEquals(replacement))
            assertFalse(staged.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun onlyUnmodifiedBytesMatchOfficialDigest() {
        val file = File.createTempFile("release-digest", ".apk")
        try {
            file.writeText("abc")
            val expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
            assertTrue(matchesDigest(file, expected))
            file.writeText("changed")
            assertFalse(matchesDigest(file, expected))
        } finally {
            file.delete()
        }
    }
}
