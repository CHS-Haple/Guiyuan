package com.chaners.guiyuan.system

/** Only exact app-owned captures are eligible; explicit exports are never managed. */
internal object TraceRetentionPolicy {
    const val MAX_FILES = 20
    const val MAX_BYTES = 1_073_741_824L
    private val autoName = Regex(
        "Guiyuan-Trace-[0-9]{8}-[0-9]{4}-[0-9]{8}-[0-9]{6}-" +
            "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}[.]perfetto-trace"
    )

    fun isManagedName(name: String): Boolean = autoName.matches(name)

    data class Entry(val id: Long, val name: String, val addedSeconds: Long, val bytes: Long) {
        fun eligible(): Boolean = id > 0 && isManagedName(name) && addedSeconds > 0 && bytes > 0
    }

    data class Record(val id: String, val names: Set<String>)

    /** Prefer newer retained records; never expire a referenced trace by calendar age. */
    fun overBudget(records: List<Record>, entries: List<Entry>): Set<String> {
        val byName = entries.filter(Entry::eligible).groupBy(Entry::name)
        val keptFiles = mutableSetOf<Long>()
        val removed = mutableSetOf<String>()
        var fileCount = 0
        var totalBytes = 0L
        records.forEach { record ->
            val files = record.names.flatMap { byName[it].orEmpty() }
                .distinctBy(Entry::id).filterNot { it.id in keptFiles }
            val groupBytes = files.sumOf(Entry::bytes)
            if (files.size > MAX_FILES - fileCount || groupBytes > MAX_BYTES - totalBytes) {
                removed += record.id
            } else {
                keptFiles += files.map(Entry::id)
                fileCount += files.size
                totalBytes += groupBytes
            }
        }
        return removed
    }

    fun unreferenced(entries: List<Entry>, keptNames: Set<String>): List<Entry> =
        entries.filter { it.eligible() && it.name !in keptNames }
}
