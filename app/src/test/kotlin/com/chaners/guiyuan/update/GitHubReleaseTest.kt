package com.chaners.guiyuan.update

import android.app.Application
import java.net.URI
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
    private val sampleTag = "v1.2.0"
    private val legacyTag = "v1.2.2"
    private val stableJson = """
        {
          "schema": 1,
          "tag": "v1.2.0",
          "build": "20261225-2091",
          "html_url": "https://untrusted.invalid",
          "notes": "### 简体中文\n\n#### 新增\n\n- 功能\n\n### English\n\n#### Added\n\n- Feature",
          "apk": {"name":"Guiyuan-1.2.0-HyperOS-20261225-2091-release.apk","size":6306046,"sha256":"284d055ef3628ccaf0c173dc410fc0104dd43cecc13d58af070040b1d79e0496"},
          "history": [{"tag":"v1.1.0","notes":"Earlier notes"}]
        }
    """.trimIndent()

    private fun parse(json: String = stableJson) = parseUpdateManifest(json, sampleTag)

    @Test
    fun officialReleaseUsesItsVerifiedAssetBuildAndFixedPage() {
        val release = (parse() as ReleaseCheck.Success).release
        assertEquals("1.2.0", release.version)
        assertEquals("20261225-2091", release.build.toString())
        assertEquals("https://github.com/CHS-Haple/Guiyuan/releases/tag/v1.2.0", release.pageUrl)
        assertEquals("https://github.com/CHS-Haple/Guiyuan/releases/download/v1.2.0/Guiyuan-1.2.0-HyperOS-20261225-2091-release.apk", release.downloadUrl())
        assertEquals(6306046L, release.asset?.size)
        assertEquals(ReleaseComparison.UpdateAvailable, compareRelease(release.version, "20261225-2090", release))
        assertEquals(ReleaseComparison.Current, compareRelease(release.version, "20261225-2091", release))
        assertEquals(ReleaseComparison.InstalledNewer, compareRelease(release.version, "20261225-2094", release))
        assertEquals(ReleaseComparison.Unknown, compareRelease(release.version, "invalid", release))
        assertEquals(ReleaseComparison.InstalledNewer, compareRelease("1.10.0", "20261224-2090", release))
    }

    @Test
    fun parsesTheSharedPublisherFixture() {
        val json = requireNotNull(javaClass.getResourceAsStream("/update-manifest-v1.json"))
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        val result = parseUpdateManifest(json, legacyTag) as ReleaseCheck.Success
        assertEquals("20261226-2107", result.release.build.toString())
        assertEquals("正式版本日志", result.release.notes)
        assertEquals("signed APK fixture".toByteArray().size.toLong(), result.release.asset?.size)
        assertEquals(listOf(sampleTag, "v1.0.0"), result.history?.map { it.tag })
        assertEquals("https://github.com/CHS-Haple/Guiyuan/releases/download/v1.2.2/Guiyuan-1.2.2-HyperOS-20261226-2107-release.apk",
            result.release.downloadUrl())
    }

    @Test
    fun rejectsMismatchedTagSchemaBuildAndAsset() {
        val expected = ReleaseCheck.Failed(UpdateFailure.InvalidRelease)
        assertEquals(expected, parse(stableJson.replace("\"schema\": 1", "\"schema\": 2")))
        assertEquals(expected, parse(stableJson.replace("-release.apk", "-canary.apk")))
        assertEquals(expected, parse(stableJson.replace("20261225", "20260230")))
        assertEquals(expected, parse(stableJson.replace(sampleTag, "v1.2.0-rc1")))
        assertEquals(expected, parseUpdateManifest(stableJson, "v1.2.1"))
        assertEquals(expected, parse(stableJson.replace("6306046", "0")))
        assertEquals(expected, parse("{invalid"))
    }

    @Test
    fun historyIsOptionalPresentationAndCannotRevokeLatestAsset() {
        val valid = parse() as ReleaseCheck.Success
        assertEquals(listOf(HistoricalReleaseNote("v1.1.0", "Earlier notes")), valid.history)
        val invalidHistory = parse(stableJson.replace("v1.1.0", "v1.3.0")) as ReleaseCheck.Success
        assertEquals(valid.release, invalidHistory.release)
        org.junit.Assert.assertNull(invalidHistory.history)
    }

    @Test
    fun onlyFollowsTheOfficialStableAssetRedirectChain() {
        val latest = URI.create("https://github.com/CHS-Haple/Guiyuan/releases/latest/download/update.json")
        val tagged = URI.create("https://github.com/CHS-Haple/Guiyuan/releases/download/v1.2.0/update.json")
        val cdn = URI.create("https://release-assets.githubusercontent.com/github-production-release-asset/1378689448/36a49488-c711-41d2-a4cc-dfd68de0c063?signature=test")
        assertEquals(tagged, manifestRedirect(latest, tagged.toString()))
        assertEquals(tagged, manifestRedirect(latest, tagged.rawPath))
        assertEquals(sampleTag, manifestTag(tagged))
        assertEquals(cdn, manifestRedirect(tagged, cdn.toString()))
        for (bad in listOf(null, "http://github.com" + tagged.rawPath,
            "https://github.com.evil.invalid" + tagged.rawPath,
            "https://github.com:444" + tagged.rawPath,
            "https://other@github.com" + tagged.rawPath,
            tagged.toString().replace("update.json", "other.json"),
            tagged.toString().replace(sampleTag, "nightly"),
            tagged.toString() + "?q=1", cdn.toString())) {
            org.junit.Assert.assertNull(manifestRedirect(latest, bad))
        }
        org.junit.Assert.assertNull(manifestRedirect(tagged, "https://evil.invalid/asset"))
        org.junit.Assert.assertNull(manifestRedirect(tagged, "https://release-assets.githubusercontent.com.evil.invalid/asset"))
        org.junit.Assert.assertNull(manifestRedirect(tagged, "http://release-assets.githubusercontent.com/asset"))
        org.junit.Assert.assertNull(manifestRedirect(cdn, tagged.toString()))
    }

    @Test
    fun legacyBridgeRequiresTheExactMissingTaggedManifest() {
        val tagged = URI.create("https://github.com/CHS-Haple/Guiyuan/releases/download/v1.2.2/update.json")
        assertTrue(legacyManifestMissing(tagged, 404))
        assertFalse(legacyManifestMissing(tagged, 403))
        assertFalse(legacyManifestMissing(tagged, 503))
        assertFalse(legacyManifestMissing(URI.create(tagged.toString().replace(legacyTag, "v1.2.3")), 404))
        assertFalse(legacyManifestMissing(URI.create(tagged.toString().replace("github.com", "release-assets.githubusercontent.com")), 404))
        assertFalse(legacyManifestMissing(URI.create("https://github.com/CHS-Haple/Guiyuan/releases/latest/download/update.json"), 404))
    }

    @Test
    fun legacyParserAcceptsOnlyTheFixedStableTag() {
        val body = """
            {"draft":false,"prerelease":false,"tag_name":"v1.2.2","body":"Public notes",
            "assets":[{"state":"uploaded","name":"Guiyuan-1.2.2-HyperOS-20261226-2107-release.apk",
            "size":6412598,"digest":"sha256:${"a".repeat(64)}"}]}
        """.trimIndent()
        val release = (parseLegacyRelease(body) as ReleaseCheck.Success).release
        assertEquals("20261226-2107", release.build.toString())
        assertEquals(6412598L, release.asset?.size)
        assertEquals("https://github.com/CHS-Haple/Guiyuan/releases/download/v1.2.2/Guiyuan-1.2.2-HyperOS-20261226-2107-release.apk", release.downloadUrl())
        assertEquals(ReleaseCheck.Failed(UpdateFailure.InvalidRelease), parseLegacyRelease(body.replace(legacyTag, "v1.2.3")))
        assertEquals(ReleaseCheck.Failed(UpdateFailure.InvalidRelease), parseLegacyRelease(body.replace("prerelease\":false", "prerelease\":true")))
    }

    @Test
    fun downloadRequiresOfficialDigestAndAccessDenialIsNotAlwaysRateLimiting() {
        assertEquals(ReleaseCheck.Failed(UpdateFailure.InvalidRelease),
            parse(stableJson.replace("284d055ef", "invalid")))
        assertEquals(ReleaseCheck.Failed(UpdateFailure.AccessDenied, 403), classifyReleaseHttpFailure(403, ReleaseRateLimitHeaders(remaining = "42"), false))
        assertEquals(ReleaseCheck.Failed(UpdateFailure.RateLimited, 403), classifyReleaseHttpFailure(403, ReleaseRateLimitHeaders(remaining = "0"), false))
        assertEquals(UpdateFailure.RateLimited, classifyReleaseHttpFailure(403, ReleaseRateLimitHeaders("42", "60"), false).reason)
        assertEquals(UpdateFailure.RateLimited, classifyReleaseHttpFailure(429, ReleaseRateLimitHeaders(), false).reason)
        assertEquals(UpdateFailure.NoRelease, classifyReleaseHttpFailure(410, ReleaseRateLimitHeaders(), false).reason)
        assertEquals(UpdateFailure.AccessDenied, classifyReleaseHttpFailure(401, ReleaseRateLimitHeaders(), false).reason)
        assertEquals(UpdateFailure.InvalidRelease, classifyReleaseHttpFailure(400, ReleaseRateLimitHeaders(), false).reason)
        assertEquals(UpdateFailure.Network, classifyReleaseHttpFailure(503, ReleaseRateLimitHeaders(), false).reason)
    }

    @Test
    fun rateLimitBodyAndServerRetryDeadline() {
        val now = 1_000_000L
        assertTrue(isRateLimitMessage("API rate limit exceeded for this address."))
        assertTrue(isRateLimitMessage("You have exceeded a secondary rate limit."))
        assertFalse(isRateLimitMessage("Access denied"))
        val primary = classifyReleaseHttpFailure(403, ReleaseRateLimitHeaders(resetEpoch = "1300"), true, now)
        assertEquals(ReleaseCheck.Failed(UpdateFailure.RateLimited, 403, 1_300_000L), primary)
        val secondary = classifyReleaseHttpFailure(429, ReleaseRateLimitHeaders(retryAfter = "120"), false, now)
        assertEquals(ReleaseCheck.Failed(UpdateFailure.RateLimited, 429, 1_120_000L), secondary)
        assertEquals(ReleaseCheck.Failed(UpdateFailure.AccessDenied, 403),
            classifyReleaseHttpFailure(403, ReleaseRateLimitHeaders(resetEpoch = "1300"), false, now))
        assertEquals(ReleaseCheck.Failed(UpdateFailure.RateLimited, 429),
            classifyReleaseHttpFailure(429, ReleaseRateLimitHeaders(retryAfter = Long.MAX_VALUE.toString()), false, now))
    }

    @Test
    fun releaseNotesSelectActualLanguageWithoutTranslation() {
        val notes = (parse() as ReleaseCheck.Success).release.notes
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
