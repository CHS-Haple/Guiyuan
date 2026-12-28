package com.chaners.guiyuan.system

import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RootShellTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun recoveryDeletesOnlyRootOutputFiles() {
        val dir = temp.newFolder()
        val abandoned = File(dir, "guiyuan-root-abandoned.log").apply { writeText("old") }
        val other = File(dir, "guiyuan-perfetto-abandoned.partial").apply { writeText("trace") }
        val otherLog = File(dir, "user.log").apply { writeText("user") }
        val folder = File(dir, "guiyuan-root-folder.log").apply { mkdir() }
        RootShell.removeAbandonedRootOutputs(dir)
        assertFalse(abandoned.exists())
        assertTrue(other.exists())
        assertTrue(otherLog.exists())
        assertTrue(folder.isDirectory)
    }

    @Test
    fun childHoldingStandardOutputCannotBlockCompletedCommand() = runBlocking {
        val dir = temp.newFolder()
        val result =
            withTimeout(2_500) {
                RootShell.execute(
                    ProcessBuilder("sh", "-c", "printf 'ready\\n'; sleep 4 &"),
                    timeoutSeconds = 1,
                    cacheDir = dir,
                )
            }

        assertTrue(result.isSuccess)
        assertEquals("ready\n", result.output)
        assertTrue(dir.listFiles().isNullOrEmpty())
    }

    @Test
    fun nonzeroExitRetainsOutputAndExitCode() = runBlocking {
        val dir = temp.newFolder()
        val result = RootShell.execute(
            ProcessBuilder("sh", "-c", "printf 'failed\\n' >&2; exit 7"),
            timeoutSeconds = 3,
            cacheDir = dir,
        )

        assertEquals(7, result.exitCode)
        assertEquals("failed\n", result.output)
        assertFalse(result.timedOut)
        assertFalse(result.truncated)
        assertEquals(null, result.error)
        assertFalse(result.isSuccess)
        assertTrue(dir.listFiles().isNullOrEmpty())
    }

    @Test
    fun timeoutCapturesPartialOutputAndRemovesFile() = runBlocking {
        val dir = temp.newFolder()
        val result =
            withTimeout(5_000) {
                RootShell.execute(
                    ProcessBuilder("sh", "-c", "printf 'started\\n'; sleep 8"),
                    timeoutSeconds = 1,
                    cacheDir = dir,
                )
            }

        assertTrue(result.timedOut)
        assertFalse(result.isSuccess)
        assertTrue(result.output.contains("started"))
        assertTrue(dir.listFiles().isNullOrEmpty())
    }

    @Test
    fun largeCaptureRetainsRecentCompleteLines() = runBlocking {
        val dir = temp.newFolder()
        val result =
            withTimeout(5_000) {
                RootShell.execute(
                    ProcessBuilder(
                        "sh",
                        "-c",
                        "yes 'old entry' | head -c 2300000; printf '\\nLATEST\\n'",
                    ),
                    timeoutSeconds = 3,
                    cacheDir = dir,
                )
            }

        assertTrue(result.isSuccess)
        assertTrue(result.truncated)
        assertTrue(result.output.startsWith("old entry\n"))
        assertTrue(result.output.endsWith("LATEST\n"))
        assertTrue(result.output.toByteArray(Charsets.UTF_8).size <= 2 * 1024 * 1024)
        assertTrue(dir.listFiles().isNullOrEmpty())
    }

    @Test
    fun cancellingCommandStopsItsProcessAndRemovesFile() = runBlocking {
        val dir = temp.newFolder()
        val pidFile = File(dir, "pid")
        // Publish a complete PID before the reader sees the file.
        val pendingPid = File(dir, "pid.pending")
        val job =
            async {
                RootShell.execute(
                    ProcessBuilder(
                        "sh",
                        "-c",
                        "printf '%s' \$\$ > '${pendingPid.absolutePath}' && " +
                            "mv '${pendingPid.absolutePath}' '${pidFile.absolutePath}' && exec sleep 12",
                    ),
                    timeoutSeconds = 12,
                    cacheDir = dir,
                )
            }

        val pid =
            withTimeout(3_000) {
                while (!pidFile.isFile) delay(20)
                pidFile.readText().trim().toLong()
            }
        withTimeout(3_000) { job.cancelAndJoin() }

        assertFalse(ProcessHandle.of(pid).map { it.isAlive }.orElse(false))
        assertTrue(dir.listFiles()?.none { it.name.startsWith("guiyuan-root-") } == true)
    }
}
