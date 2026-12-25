package com.chaners.guiyuan.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
