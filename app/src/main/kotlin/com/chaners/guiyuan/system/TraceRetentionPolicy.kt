package com.chaners.guiyuan.system

/** The exact automatic filename namespace; copies, exports and ambiguous old names are excluded. */
internal object TraceRetentionPolicy {
    const val MAX_FILES = 20
    const val MAX_BYTES = 1_073_741_824L
    const val MAX_AGE_SECONDS = 7L * 24 * 60 * 60
    private val autoName = Regex(
        "Guiyuan-Trace-[0-9]{8}-[0-9]{4}-[0-9]{8}-[0-9]{6}-" +
            "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}[.]perfetto-trace"
    )

    fun isManagedName(name: String): Boolean = autoName.matches(name)

    data class Entry(val id: Long, val name: String, val addedSeconds: Long, val bytes: Long) {
        fun eligible(): Boolean = id > 0 && TraceRetentionPolicy.isManagedName(name) && addedSeconds > 0 && bytes > 0
    }

    /** Keep newest first; protect the just-published file even when the clock changed. */
    fun expired(entries: List<Entry>, nowSeconds: Long, protectedId: Long? = null): List<Entry> {
        val owned = entries.filter(Entry::eligible)
        val protected = owned.firstOrNull { it.id == protectedId }
        var count = if (protected == null) 0 else 1
        var bytes = protected?.bytes ?: 0L
        var capacityReached = false
        return owned.sortedWith(compareByDescending<Entry> { it.addedSeconds }.thenByDescending { it.id })
            .filter { entry ->
                when {
                    entry.id == protectedId -> false
                    nowSeconds >= entry.addedSeconds && nowSeconds - entry.addedSeconds > MAX_AGE_SECONDS -> true
                    capacityReached || count >= MAX_FILES || entry.bytes > MAX_BYTES - bytes -> {
                        capacityReached = true
                        true
                    }
                    else -> {
                        count++
                        bytes += entry.bytes
                        false
                    }
                }
            }
    }
}
