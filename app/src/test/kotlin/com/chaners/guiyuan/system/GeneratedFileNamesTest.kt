package com.chaners.guiyuan.system

import com.chaners.guiyuan.BuildConfig
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratedFileNamesTest {
    private val time = OffsetDateTime.parse("2026-12-06T14:03:25+08:00")

    @Test
    fun exportNamesPreserveExistingKindBuildAndTimeFormat() {
        assertEquals("Guiyuan-Diagnostic-${BuildConfig.BUILD_ID}-20261206-140325.txt",
            GeneratedFileNames.create("Guiyuan-Diagnostic-", ".txt", time))
        assertEquals("Guiyuan-Config-${BuildConfig.BUILD_ID}-20261206-140325.json",
            GeneratedFileNames.create("Guiyuan-Config-", ".json", time))
    }

    @Test
    fun managedFilesWithSameTimeGetDistinctNames() {
        val suffix = ".perfetto-trace"
        val first = GeneratedFileNames.create("Guiyuan-Trace-", suffix, time, unique = true)
        val second = GeneratedFileNames.create("Guiyuan-Trace-", suffix, time, unique = true)
        assertNotEquals(first, second)
        assertTrue(first.startsWith("Guiyuan-Trace-${BuildConfig.BUILD_ID}-20261206-140325-"))
        assertTrue(first.endsWith(suffix))
    }
}
