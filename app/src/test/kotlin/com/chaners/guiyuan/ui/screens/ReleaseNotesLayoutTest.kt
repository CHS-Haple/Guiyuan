package com.chaners.guiyuan.ui.screens

import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.update.formatTitledNote
import com.chaners.guiyuan.update.releaseNoteParagraphs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesLayoutTest {
    @Test
    fun keepsDescriptionParagraphsWithinTheirTitledBullet() {
        val paragraphs = releaseNoteParagraphs(
            "#### Improved\n\n- **Layout**\n\n  First description.\n\n  Second description.\n\n- **Search:** Another entry.\n\n#### Fixed\n\n- **Status bar**\n\n  Fix description.",
        ).map(::formatTitledNote)
        assertEquals("- **Layout**\nFirst description.\n\nSecond description.", paragraphs[1])
        assertEquals("- **Search**\nAnother entry.", paragraphs[2])
        assertEquals(
            listOf(0.dp, 8.dp, 16.dp, 24.dp, 8.dp),
            paragraphs.mapIndexed { index, paragraph -> releaseNoteGap(paragraphs.getOrNull(index - 1), paragraph) },
        )
        assertTrue(ReleaseNoteBodyGap < releaseNoteGap(paragraphs[1], paragraphs[2]))
        assertTrue(releaseNoteGap(paragraphs[3], paragraphs[4]) < releaseNoteGap(paragraphs[2], paragraphs[3]))
    }

    @Test
    fun uncategorizedAndMultilineNotesKeepEntrySpacing() {
        val intro = "Intro"
        assertEquals(0.dp, releaseNoteGap(null, intro))
        assertEquals(16.dp, releaseNoteGap(intro, "Following note"))
        assertEquals(16.dp, releaseNoteGap(intro, "# Not a heading\nbody"))
    }
}
