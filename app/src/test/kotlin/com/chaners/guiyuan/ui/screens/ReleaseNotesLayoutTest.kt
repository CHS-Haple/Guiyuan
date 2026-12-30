package com.chaners.guiyuan.ui.screens

import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.update.HistoricalReleaseNote
import com.chaners.guiyuan.update.ReleaseBuild
import com.chaners.guiyuan.update.StableRelease
import com.chaners.guiyuan.update.combineReleaseHistoryNotes
import com.chaners.guiyuan.update.formatTitledNote
import com.chaners.guiyuan.update.localizedReleaseNotes
import com.chaners.guiyuan.update.needsReleaseHistory
import com.chaners.guiyuan.update.releaseNoteParagraphs
import com.chaners.guiyuan.update.selectIntermediateReleaseNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesLayoutTest {
    @Test
    fun keepsDescriptionParagraphsWithinTheirTitledBullet() {
        val paragraphs = releaseNoteParagraphs(
            "#### Improved\n\n- **Layout**\n\n  First description.\n\n  Second description.\n\n- **Search:** Another entry.\n\n#### Fixed\n\n- **Status bar**\n\n  Fix description.",
        ).map(::formatTitledNote)
        assertEquals(
            ReleaseNoteBody("**Layout**", listOf("First description.", "Second description.")),
            releaseNoteBody(paragraphs[1].removePrefix("- ")),
        )
        assertEquals(
            ReleaseNoteBody("**Search**", listOf("Another entry.")),
            releaseNoteBody(paragraphs[2].removePrefix("- ")),
        )
        assertEquals(
            listOf(0.dp, 8.dp, 16.dp, 24.dp, 8.dp),
            paragraphs.mapIndexed { index, paragraph -> releaseNoteGap(paragraphs.getOrNull(index - 1), paragraph) },
        )
        assertTrue(ReleaseNoteBodyGap < ReleaseNoteTitleGap)
        assertTrue(ReleaseNoteTitleGap < releaseNoteGap(paragraphs[1], paragraphs[2]))
        assertTrue(releaseNoteGap(paragraphs[3], paragraphs[4]) < releaseNoteGap(paragraphs[2], paragraphs[3]))
    }

    @Test
    fun retainsPlainNotesAndInlineFormatting() {
        assertEquals(
            ReleaseNoteBody(null, listOf("Plain bullet\ncontinued with **emphasis**", "and `code`")),
            releaseNoteBody("Plain bullet\ncontinued with **emphasis**\n\nand `code`"),
        )
        assertEquals(
            ReleaseNoteBody(null, listOf("**Emphasis** in a line\ncontinued")),
            releaseNoteBody("**Emphasis** in a line\ncontinued"),
        )
        assertEquals(
            ReleaseNoteBody(null, listOf("**Bold paragraph**", "Body")),
            releaseNoteBody("**Bold paragraph**\n\nBody"),
        )
        assertEquals(
            ReleaseNoteBody("**界面**", listOf("使用 `Glass` 和 **原生组件**。", "修复布局。")),
            releaseNoteBody("**界面**\n使用 `Glass` 和 **原生组件**。\n\n修复布局。"),
        )
    }

    @Test
    fun rendersAdjacentAndCombinedHistoryWithTheSameHierarchy() {
        fun entry(tag: String, zh: String, en: String) =
            HistoricalReleaseNote(tag, "### 简体中文\n\n$zh\n\n### English\n\n$en")
        val current = entry(
            "v1.2.3",
            "#### 优化\n- **软件更新**\n\n  静态更新。\n\n  保留 **历史日志**。\n#### 修复\n- 普通修复。\n#### 上游依赖更新\n- **MIUIX** `B` → `C`",
            "#### Improved\n- **Software updates**\n\n  Static updates.\n\n  Keep **release history**.\n#### Fixed\n- Plain fix.\n#### Upstream dependency updates\n- **MIUIX** `B` → `C`",
        )
        val latest = StableRelease(current.version, requireNotNull(ReleaseBuild.parse("20261230-2122")), current.tag, current.notes)
        val history = listOf(
            current,
            entry("v1.2.2",
                "#### 优化\n- **软件更新：** 统一排版。\n#### 上游依赖更新\n- **MIUIX：** `A` → `B`",
                "#### Improved\n- **Software updates:** Unify layout.\n#### Upstream dependency updates\n- **MIUIX:** `A` → `B`"),
            entry("v1.2.1",
                "#### 新增\n- **软件更新：** 检查更新。\n#### 优化\n- **软件更新：** 统一排版。",
                "#### Added\n- **Software updates:** Check updates.\n#### Improved\n- **Software updates:** Unify layout."),
            entry("v1.2.0",
                "#### 优化\n- **软件更新：** 保留旧设置。\n#### 移除\n- 移除旧实现。",
                "#### Improved\n- **Software updates:** Keep existing settings.\n#### Removed\n- Remove old implementation."),
            HistoricalReleaseNote("v1.1.0", "Installed version, not displayed"),
        )
        assertFalse(needsReleaseHistory("1.2.2", latest.version))
        for (chinese in listOf(true, false)) {
            val title = if (chinese) "**软件更新**" else "**Software updates**"
            val improvement = if (chinese) "#### 优化" else "#### Improved"
            val added = if (chinese) "#### 新增" else "#### Added"
            val removed = if (chinese) "#### 移除" else "#### Removed"
            fun combinedArticle(installed: String): List<String> {
                val intermediate = requireNotNull(selectIntermediateReleaseNotes(installed, latest, history))
                return requireNotNull(combineReleaseHistoryNotes(latest, intermediate, chinese))
            }
            fun groupBody(article: List<String>, category: String, title: String): ReleaseNoteBody =
                article.drop(article.indexOf(category) + 1).takeWhile { !it.startsWith("#### ") }
                    .map { releaseNoteBody(it.removePrefix("- ")) }.single { it.title == title }

            val direct = releaseNoteParagraphs(localizedReleaseNotes(latest.notes, chinese)).map(::formatTitledNote)
            val combined = combinedArticle("1.2.0")
            val wideRange = combinedArticle("1.1.0")
            val original = groupBody(direct, improvement, title)
            assertEquals(2, original.paragraphs.size)
            val merged = groupBody(combined, improvement, title)
            assertEquals(original.paragraphs + if (chinese) "统一排版。" else "Unify layout.", merged.paragraphs)
            assertEquals(merged.paragraphs + if (chinese) "保留旧设置。" else "Keep existing settings.",
                groupBody(wideRange, improvement, title).paragraphs)
            assertEquals(1, groupBody(combined, added, title).paragraphs.size)
            assertTrue(removed in wideRange)
            assertTrue(wideRange.contains(if (chinese) "- 普通修复。" else "- Plain fix."))
            val dependency = wideRange.map { releaseNoteBody(it.removePrefix("- ")) }.single { it.title == "**MIUIX**" }
            assertEquals(listOf("`A` → `C`"), dependency.paragraphs)
        }
    }

    @Test
    fun uncategorizedAndMultilineNotesKeepEntrySpacing() {
        val intro = "Intro"
        assertEquals(0.dp, releaseNoteGap(null, intro))
        assertEquals(16.dp, releaseNoteGap(intro, "Following note"))
        assertEquals(16.dp, releaseNoteGap(intro, "# Not a heading\nbody"))
    }
}
