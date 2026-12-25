package com.chaners.guiyuan.system

import com.chaners.guiyuan.BuildConfig
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun shareCleanupAcceptsOnlyExactAutomaticNamespace() {
        val prefix = "Guiyuan-Share-Diagnostic-"
        val name = GeneratedFileNames.create(prefix, ".txt", time, unique = true)
        assertTrue(GeneratedFileNames.isManagedShareName(name, prefix))
        assertFalse(GeneratedFileNames.isManagedShareName(name, "Guiyuan-Share-Performance-"))
        assertFalse(GeneratedFileNames.isManagedShareName(name.replace(".txt", " (1).txt"), prefix))
        assertFalse(GeneratedFileNames.isManagedShareName(
            "Guiyuan-Share-Diagnostic-20261206-2059-20261206-140325.txt", prefix))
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
