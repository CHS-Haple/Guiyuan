package com.chaners.guiyuan.update

import org.json.JSONArray
import org.json.JSONException

internal data class HistoricalReleaseNote(val tag: String, val notes: String) {
    val version: String get() = tag.removePrefix("v")
}

internal data class ReleaseHistoryPage(val entries: List<HistoricalReleaseNote>, val count: Int)

internal sealed interface ReleaseHistoryFetch {
    data class Success(val entries: List<HistoricalReleaseNote>) : ReleaseHistoryFetch
    data class Failed(val failure: ReleaseCheck.Failed) : ReleaseHistoryFetch
}

internal fun compareReleaseVersions(first: String, second: String): Int? {
    if (!validReleaseVersion(first) || !validReleaseVersion(second)) return null
    val a = first.split('.').map(String::toInt)
    val b = second.split('.').map(String::toInt)
    return a.zip(b).firstOrNull { (left, right) -> left != right }
        ?.let { (left, right) -> left.compareTo(right) } ?: 0
}

/** Adjacent patch releases cannot have a stable semantic version in between. */
internal fun needsReleaseHistory(installed: String, latest: String): Boolean {
    if (compareReleaseVersions(latest, installed) != 1) return false
    val a = installed.split('.').map(String::toInt)
    val b = latest.split('.').map(String::toInt)
    return a[0] != b[0] || a[1] != b[1] || b[2] - a[2] != 1
}

/** Historical records never supply download metadata or authority. */
internal fun parseReleaseHistoryPage(json: String): ReleaseHistoryPage? = try {
    val array = JSONArray(json)
    val entries = buildList {
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            if (item.getBoolean("draft") || item.getBoolean("prerelease")) continue
            val tag = item.getString("tag_name")
            if (!validReleaseVersion(tag.removePrefix("v"))) continue
            add(HistoricalReleaseNote(tag, item.optString("body", "").takeUnless { item.isNull("body") }.orEmpty()))
        }
    }
    ReleaseHistoryPage(entries, array.length())
} catch (_: JSONException) {
    null
}

/** A complete scan must contain both ends of the requested release range. */
internal fun selectIntermediateReleaseNotes(
    installed: String,
    latest: StableRelease,
    entries: List<HistoricalReleaseNote>,
): List<HistoricalReleaseNote>? {
    if (!needsReleaseHistory(installed, latest.version)) return null
    if (entries.none { it.version == installed } ||
        entries.count { it.version == latest.version } != 1 ||
        entries.none { it.tag == latest.tag }) return null
    val intermediate = entries.filter {
        compareReleaseVersions(it.version, installed) == 1 &&
            compareReleaseVersions(it.version, latest.version) == -1
    }
    if (intermediate.map { it.version }.distinct().size != intermediate.size ||
        intermediate.any { it.notes.isBlank() } ||
        intermediate.sumOf { it.notes.toByteArray(Charsets.UTF_8).size.toLong() } > 512L * 1024L) return null
    return intermediate.sortedWith { a, b -> compareReleaseVersions(b.version, a.version) ?: 0 }
}

private enum class NoteCategory(val chinese: String, val english: String) {
    Added("新增", "Added"),
    Improved("优化", "Improved"),
    Fixed("修复", "Fixed"),
    Removed("移除", "Removed"),
    Dependencies("上游依赖更新", "Upstream dependency updates"),
    Notes("版本说明", "Version notes");

    fun label(chinese: Boolean): String = if (chinese) this.chinese else english
}

/** A strict format boundary avoids silently dropping notes with unexpected headings. */
private fun categorizedNotes(entry: HistoricalReleaseNote, chinese: Boolean): Map<NoteCategory, List<String>>? {
    val headings = entry.notes.lines().map(String::trim)
    if (headings.count { it == "### 简体中文" } != 1 || headings.count { it == "### English" } != 1) return null
    val groups = mutableMapOf<NoteCategory, MutableList<String>>()
    var category: NoteCategory? = null
    val paragraphs = releaseNoteParagraphs(localizedReleaseNotes(entry.notes, chinese))
    for (paragraph in paragraphs) {
        when {
            paragraph.startsWith("#### ") -> {
                val heading = paragraph.removePrefix("#### ")
                category = when (heading) {
                    "验证说明", "Validation note" -> NoteCategory.Notes
                    else -> NoteCategory.entries.firstOrNull { it.label(chinese) == heading } ?: return null
                }
            }
            paragraph.startsWith("- ") -> {
                val destination = category ?: return null
                groups.getOrPut(destination) { mutableListOf() }.add(paragraph)
            }
            paragraph.startsWith("#") -> return null
            paragraph.startsWith("本次更新汇总 ") || paragraph.startsWith("This release summarizes the user-facing changes from ") -> Unit
            else -> groups.getOrPut(NoteCategory.Notes) { mutableListOf() }
                .add("- **v${entry.version}${if (chinese) "：" else ":"}** $paragraph")
        }
    }
    return groups.takeIf { it.keys.any { category -> category != NoteCategory.Notes } }
}

private data class DependencyStep(val index: Int, val label: String, val from: String, val to: String, val detail: String)

/** Merge only exact, contiguous transitions; retain a single unambiguous migration explanation. */
private val dependencyTransition = Regex("^- \\*\\*([^*]+)\\*\\* `([^`]+)` → `([^`]+)`(.*)$")

internal fun mergeDependencyTransitions(items: List<String>): List<String> {
    val steps = items.mapIndexedNotNull { index, item ->
        dependencyTransition.matchEntire(item)?.destructured?.let { (label, from, to, tail) ->
            val detail = tail.trim().takeUnless { it == "." || it == "。" }.orEmpty()
            if (detail.contains('→') || detail.contains('`') ||
                (detail.isNotEmpty() && detail.first() !in listOf(',', '，', '.', '。'))) null
            else DependencyStep(index, normalizedNoteTitle(label), from, to, detail)
        }
    }
    val replacements = mutableMapOf<Int, String>()
    val removed = mutableSetOf<Int>()
    for ((label, chain) in steps.groupBy { it.label }) {
        // A compound or unparsed entry for the same name breaks certainty.
        if (chain.size < 2 || items.count { titledNote.matchEntire(it)?.groupValues?.get(1)?.let(::normalizedNoteTitle) == label } != chain.size ||
            chain.zipWithNext().any { (newer, older) -> newer.from != older.to }) continue
        val details = chain.map { it.detail }.filter(String::isNotEmpty).distinct()
        if (details.size > 1) continue
        val detail = details.singleOrNull().orEmpty()
        replacements[chain.first().index] = "- **$label** `${chain.last().from}` → `${chain.first().to}`$detail"
        removed.addAll(chain.drop(1).map { it.index })
    }
    return items.mapIndexedNotNull { index, item ->
        if (index in removed) null else replacements[index] ?: item
    }
}

/** Equal titles in the same category share a heading while their distinct descriptions survive. */
private val titledNote = Regex("^- \\*\\*([^*]+)\\*\\* (.+)$")

private fun normalizedNoteTitle(title: String): String = title.trim().trimEnd(':', '：').trimEnd()

/** Normalize both inline and separate-line Markdown titles to one article layout. */
private val standaloneTitle = Regex("^\\*\\*([^*]+)\\*\\* (.+)$")

internal fun formatTitledNote(item: String): String =
    titledNote.matchEntire(item)?.destructured?.let { (heading, body) -> "- **${normalizedNoteTitle(heading)}**\n$body" }
        ?: standaloneTitle.matchEntire(item)?.destructured?.let { (heading, body) -> "**${normalizedNoteTitle(heading)}**\n$body" }
        ?: item

internal fun groupTitledNotes(items: List<String>): List<String> {
    val output = mutableListOf<String>()
    val positions = mutableMapOf<String, Int>()
    val seen = mutableSetOf<Pair<String, String>>()
    for (item in items.distinct()) {
        val match = titledNote.matchEntire(item)
        if (match == null) {
            output.add(item)
            continue
        }
        val (heading, body) = match.destructured
        val name = normalizedNoteTitle(heading)
        if (!seen.add(name to body)) continue
        val position = positions[name]
        if (position == null) {
            positions[name] = output.size
            output.add("- **$name**\n$body")
        } else {
            output[position] = output[position] + "\n" + body
        }
    }
    return output
}

internal fun combineReleaseHistoryNotes(
    latest: StableRelease,
    intermediate: List<HistoricalReleaseNote>,
    chinese: Boolean,
): List<String>? {
    val groups = mutableMapOf<NoteCategory, MutableList<String>>()
    val all = listOf(HistoricalReleaseNote(latest.tag, latest.notes)) + intermediate
    for (entry in all) {
        val categorized = categorizedNotes(entry, chinese) ?: return null
        for ((category, items) in categorized) groups.getOrPut(category) { mutableListOf() }.addAll(items)
    }
    return buildList {
        for (category in NoteCategory.entries) {
            val items = groups[category]?.map { item ->
                titledNote.matchEntire(item)?.destructured?.let { (title, body) -> "- **${normalizedNoteTitle(title)}** $body" } ?: item
            }?.distinct().orEmpty()
            if (items.isEmpty()) continue
            add("#### ${category.label(chinese)}")
            val ordered = if (category == NoteCategory.Dependencies) mergeDependencyTransitions(items) else items
            addAll(groupTitledNotes(ordered))
        }
    }
}
