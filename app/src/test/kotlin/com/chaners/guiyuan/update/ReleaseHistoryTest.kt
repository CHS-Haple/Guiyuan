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
        const val IMPROVED_EN = "#### Improved"
        const val IMPROVED_ZH = "#### 优化"
        const val PREVIOUS_TAG = "v1.2.0"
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
        assertEquals(listOf(HistoricalReleaseNote(PREVIOUS_TAG, "notes"), HistoricalReleaseNote("v1.1.0", "older")),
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
        val history = HistoricalReleaseNote(PREVIOUS_TAG, bilingual(
            "#### 新增\n\n- 新功能\n\n#### 优化\n\n- **运行诊断：** 旧内容\n- **界面** 保持内容\n\n#### 修复\n\n- 修复 B",
            "#### Improved\n\n- **Diagnostics:** Old detail",
        ))
        assertEquals(listOf("#### 新增", "- 新功能", IMPROVED_ZH,
            "- **运行诊断**\n新内容\n\n旧内容", "- **界面**\n保持内容",
            "#### 修复", "- 修复 C", "- 修复 B", "#### 版本说明", "- **v1.2.1**\n验证内容"), combineReleaseHistoryNotes(latest, listOf(history), true))
        assertEquals(listOf(IMPROVED_EN, "- **Diagnostics**\nNew detail\n\nOld detail"),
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

    @Test
    fun currentReleasePreservesParagraphs() {
        val notes = bilingual(
            "#### 优化\n\n- **功能设置**\n\n  重新组织功能页及搜索结果，优先展示内容布局和尺寸与位置设置。\n\n" +
                "  调整单卡信号排列、双卡开关及双卡信号排列的顺序。\n- **电量数字居中**\n\n  保留已有配置。",
            "#### Improved\n\n- **Interface and interactions**\n\n  Unify Glass contours and corners and refine floating navigation action\n" +
                "  transitions and touch behavior.\n\n  Improve side navigation and search layout in landscape and wide windows.\n" +
                "\n  Refine search materials, progressive app-bar blur and bottom sheet styling,\n  and adjust the progressive blur setting icon.",
        )
        fun article(chinese: Boolean) = releaseNoteParagraphs(localizedReleaseNotes(notes, chinese)).map(::formatTitledNote)
        assertEquals(listOf(
            IMPROVED_ZH,
            "- **功能设置**\n重新组织功能页及搜索结果，优先展示内容布局和尺寸与位置设置。\n\n调整单卡信号排列、双卡开关及双卡信号排列的顺序。",
            "- **电量数字居中**\n保留已有配置。",
        ), article(true))
        assertEquals(listOf(
            IMPROVED_EN,
            "- **Interface and interactions**\nUnify Glass contours and corners and refine floating navigation action transitions and touch behavior." +
                "\n\nImprove side navigation and search layout in landscape and wide windows." +
                "\n\nRefine search materials, progressive app-bar blur and bottom sheet styling, and adjust the progressive blur setting icon.",
        ), article(false))
    }

    @Test
    fun combinesParagraphsWithoutMergingAmbiguousDependencies() {
        val latest = release(bilingual(
            "#### 优化\n\n- **界面**\n\n  第一段\n\n  第二段\n\n#### 上游依赖更新\n\n- **MIUIX**\n\n  `B` → `C`\n\n  迁移说明",
            "#### Improved\n\n- **Interface**\n\n  First\n\n  Second",
        ))
        val history = HistoricalReleaseNote(PREVIOUS_TAG, bilingual(
            "#### 优化\n\n- **界面：** 旧内容\n\n#### 上游依赖更新\n\n- **MIUIX：** `A` → `B`",
            "#### Improved\n\n- **Interface:** Earlier",
        ))
        assertEquals(listOf(
            IMPROVED_ZH, "- **界面**\n第一段\n\n第二段\n\n旧内容",
            "#### 上游依赖更新", "- **MIUIX**\n`B` → `C`\n\n迁移说明\n\n`A` → `B`",
        ), combineReleaseHistoryNotes(latest, listOf(history), true))
        assertEquals(listOf(IMPROVED_EN, "- **Interface**\nFirst\n\nSecond\n\nEarlier"),
            combineReleaseHistoryNotes(latest, listOf(history), false))
    }
}
