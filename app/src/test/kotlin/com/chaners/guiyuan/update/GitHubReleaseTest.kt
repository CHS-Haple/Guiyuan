package com.chaners.guiyuan.update

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class GitHubReleaseTest {
    private val stableJson = """
        {
          "tag_name": "v1.2.0",
          "draft": false,
          "prerelease": false,
          "html_url": "https://untrusted.invalid",
          "body": "### 简体中文\n\n#### 新增\n\n- 功能\n\n### English\n\n#### Added\n\n- Feature",
          "assets": [{"name":"Guiyuan-1.2.0-HyperOS-20261225-2091-release.apk","state":"uploaded"}]
        }
    """.trimIndent()

    @Test
    fun officialReleaseUsesItsVerifiedAssetBuildAndFixedPage() {
        val release = (parseStableRelease(stableJson) as ReleaseCheck.Success).release
        assertEquals("1.2.0", release.version)
        assertEquals("20261225-2091", release.build.toString())
        assertEquals("https://github.com/CHS-Haple/Guiyuan/releases/tag/v1.2.0", release.pageUrl)
        assertEquals(ReleaseComparison.UpdateAvailable, compareRelease(release.version, "20261225-2090", release))
        assertEquals(ReleaseComparison.Current, compareRelease(release.version, "20261225-2091", release))
        assertEquals(ReleaseComparison.InstalledNewer, compareRelease(release.version, "20261225-2094", release))
        assertEquals(ReleaseComparison.Unknown, compareRelease(release.version, "invalid", release))
        assertEquals(ReleaseComparison.InstalledNewer, compareRelease("1.10.0", "20261224-2090", release))
    }

    @Test
    fun rejectsNonStableAmbiguousAndMalformedReleaseMetadata() {
        val expected = ReleaseCheck.Failed(UpdateFailure.InvalidRelease)
        assertEquals(expected, parseStableRelease(stableJson.replace("\"draft\": false", "\"draft\": true")))
        assertEquals(expected, parseStableRelease(stableJson.replace("\"prerelease\": false", "\"prerelease\": true")))
        assertEquals(expected, parseStableRelease(stableJson.replace("-release.apk", "-canary.apk")))
        assertEquals(expected, parseStableRelease(stableJson.replace("20261225", "20260230")))
        assertEquals(expected, parseStableRelease(stableJson.replace("v1.2.0", "v1.2.0-rc1")))
        assertEquals(expected, parseStableRelease(stableJson.replace("\"uploaded\"", "\"new\"")))
        assertEquals(expected, parseStableRelease("{invalid"))
    }

    @Test
    fun releaseNotesSelectActualLanguageWithoutTranslation() {
        val notes = (parseStableRelease(stableJson) as ReleaseCheck.Success).release.notes
        val chinese = localizedReleaseNotes(notes, true)
        val english = localizedReleaseNotes(notes, false)
        assertTrue(chinese.contains("功能"))
        assertFalse(chinese.contains("Feature"))
        assertTrue(english.contains("Feature"))
        assertFalse(english.contains("功能"))
        assertEquals("Only one section", localizedReleaseNotes("Only one section", true))
        assertEquals(listOf("#### Added", "- First item continues", "- Second item"), releaseNoteParagraphs(
            "#### Added\n\n- First item\n  continues\n- Second item",
        ))
    }
}
