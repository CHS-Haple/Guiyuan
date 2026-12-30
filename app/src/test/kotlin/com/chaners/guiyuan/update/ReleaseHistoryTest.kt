package com.chaners.guiyuan.update

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class ReleaseHistoryTest {
    private companion object {
        const val TARGET_VERSION = "1.2.1"
        const val INSTALLED_VERSION = "1.1.0"
    }
    private fun release(notes: String) =
        StableRelease(TARGET_VERSION, ReleaseBuild.parse("20261226-2106")!!, "v$TARGET_VERSION", notes)

    private fun bilingual(zh: String, en: String) = "### 简体中文\n\n$zh\n\n### English\n\n$en"

    @Test
    fun selectsOnlyIntermediateStableVersionsInNumericDescendingOrder() {
        val current = release("current")
        val entries = listOf(
            HistoricalReleaseNote("v$INSTALLED_VERSION", "installed"),
            HistoricalReleaseNote("v1.1.9", "old"),
            HistoricalReleaseNote("v1.1.10", "newer"),
            HistoricalReleaseNote("v$TARGET_VERSION", "latest"),
            HistoricalReleaseNote("v2.0.0", "outside"),
        )
        assertEquals(listOf("1.1.10", "1.1.9"), selectIntermediateReleaseNotes(INSTALLED_VERSION, current, entries)?.map { it.version })
        assertNull(selectIntermediateReleaseNotes(INSTALLED_VERSION, current, entries.drop(1)))
        assertNull(selectIntermediateReleaseNotes(INSTALLED_VERSION, current, entries + HistoricalReleaseNote("1.1.9", "ambiguous")))
        assertFalse(needsReleaseHistory("1.2.0", TARGET_VERSION))
        assertFalse(needsReleaseHistory(TARGET_VERSION, TARGET_VERSION))
        assertTrue(needsReleaseHistory(INSTALLED_VERSION, TARGET_VERSION))
    }

    @Test
    fun manifestHistoryMustBeEarlierUniqueAndInDescendingOrder() {
        fun history(json: String) = parseManifestHistory(org.json.JSONArray(json), "1.2.1")
        assertEquals(listOf(HistoricalReleaseNote("v1.2.0", "notes"), HistoricalReleaseNote("v1.1.0", "older")),
            history("""[{"tag":"v1.2.0","notes":"notes"},{"tag":"v1.1.0","notes":"older"}]"""))
        assertNull(history("""[{"tag":"v1.2.1","notes":"latest"}]"""))
        assertNull(history("""[{"tag":"v1.2.0-rc1","notes":"preview"}]"""))
        assertNull(history("""[{"tag":"v1.1.0","notes":"old"},{"tag":"v1.2.0","notes":"new"}]"""))
        assertNull(history("""[{"tag":"v1.2.0","notes":"a"},{"tag":"1.2.0","notes":"b"}]"""))
        assertNull(history("""[{"tag":"v1.2.0","notes":null}]"""))
    }

    @Test
    fun combinesCategoriesAndEqualTitlesWithoutRepeatingOrLosingDescriptions() {
        val latest = release(bilingual(
            "#### 优化\n\n- **运行诊断**\n\n  新内容\n- **界面：** 保持内容\n\n#### 修复\n\n- 修复 C\n\n#### 验证说明\n\n验证内容",
            "#### Improved\n\n- **Diagnostics**\n\n  New detail",
        ))
        val history = HistoricalReleaseNote("v1.2.0", bilingual(
            "#### 新增\n\n- 新功能\n\n#### 优化\n\n- **运行诊断：** 旧内容\n- **界面** 保持内容\n\n#### 修复\n\n- 修复 B",
            "#### Improved\n\n- **Diagnostics:** Old detail",
        ))
        assertEquals(listOf("#### 新增", "- 新功能", "#### 优化",
            "- **运行诊断**\n新内容\n旧内容", "- **界面**\n保持内容",
            "#### 修复", "- 修复 C", "- 修复 B", "#### 版本说明", "- **v1.2.1**\n验证内容"), combineReleaseHistoryNotes(latest, listOf(history), true))
        assertEquals(listOf("#### Improved", "- **Diagnostics**\nNew detail\nOld detail"),
            combineReleaseHistoryNotes(latest, listOf(history), false))
        assertNull(combineReleaseHistoryNotes(latest, listOf(history.copy(notes = "Unstructured history")), true))
    }

    @Test
    fun contiguousDependencyChainsMergeButDescriptiveOrBrokenChainsStayIntact() {
        val newer = "- **MIUIX** `B` → `C`"
        val older = "- **MIUIX：** `A` → `B`"
        assertEquals(listOf("- **MIUIX** `A` → `C`"), mergeDependencyTransitions(listOf(newer, older)))
        val withDetail = older + "，保留迁移说明"
        assertEquals(listOf("- **MIUIX** `A` → `C`，保留迁移说明"), mergeDependencyTransitions(listOf(newer, withDetail)))
        val newerDetail = newer + "，另一条迁移说明"
        assertEquals(listOf(newerDetail, withDetail), mergeDependencyTransitions(listOf(newerDetail, withDetail)))
        val broken = "- **MIUIX：** `A` → `X`"
        assertEquals(listOf(newer, broken), mergeDependencyTransitions(listOf(newer, broken)))
    }

    @Test
    fun titleLayoutNormalizesBothReleaseNoteFormats() {
        val old = releaseNoteParagraphs("- **运行诊断：** 详细内容").map(::formatTitledNote)
        val new = releaseNoteParagraphs("- **运行诊断**\n\n  详细内容").map(::formatTitledNote)
        assertEquals(listOf("- **运行诊断**\n详细内容"), old)
        assertEquals(old, new)
    }
}
