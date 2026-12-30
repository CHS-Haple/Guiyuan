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
class LegacyReleaseTest {
    private val legacyTag = "v1.2.2"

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
}
