package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TraceRetentionPolicyTest {
    private val name = "Guiyuan-Trace-20261206-2058-20261206-200800-" +
        "12345678-abcd-4abc-8abc-123456789abc.perfetto-trace"

    private fun row(id: Long, bytes: Long = 1L, filename: String = name) =
        TraceRetentionPolicy.Entry(id, filename, 2_000_000_000L, bytes)

    @Test
    fun exactNamespaceExcludesCopiesAndAmbiguousFiles() {
        assertTrue(TraceRetentionPolicy.isManagedName(name))
        assertFalse(TraceRetentionPolicy.isManagedName(name.replace("Trace-", "Trace-Export-")))
        assertFalse(TraceRetentionPolicy.isManagedName(name.replace(".perfetto-trace", " (1).perfetto-trace")))
        assertFalse(TraceRetentionPolicy.isManagedName("Guiyuan-Trace-test.perfetto-trace"))
        val invalid = listOf(row(1).copy(bytes = 0), row(2).copy(addedSeconds = 0),
            row(3, filename = "user.perfetto-trace"))
        assertTrue(TraceRetentionPolicy.unreferenced(invalid, emptySet()).isEmpty())
    }

    @Test
    fun oldLinkedTraceNeverExpiresButOrphanIsDeleted() {
        val old = row(1).copy(addedSeconds = 1L)
        assertEquals(emptyList<TraceRetentionPolicy.Entry>(),
            TraceRetentionPolicy.unreferenced(listOf(old), setOf(name)))
        assertEquals(listOf(old), TraceRetentionPolicy.unreferenced(listOf(old), emptySet()))
        val userCopy = row(2, filename = name.replace("Trace-", "Trace-Export-"))
        assertEquals(listOf(old),
            TraceRetentionPolicy.unreferenced(listOf(old, userCopy), emptySet()))
    }

    @Test
    fun capacityEvictsWholeOlderRecordsAndProtectsSharedReferences() {
        fun distinctName(id: Long) = name.replace("200800-", "2008" + id.toString().padStart(2, '0') + "-")
        val rows = (1L..21L).map { row(it, filename = distinctName(it)) }
        val refs = rows.map { TraceRetentionPolicy.Record("record" + it.id, setOf(it.name)) }
        assertEquals(setOf("record21"), TraceRetentionPolicy.overBudget(refs, rows))
        val big = (1L..5L).map { row(it, 268_435_456L, distinctName(it)) }
        val bigRefs = big.map { TraceRetentionPolicy.Record("record" + it.id, setOf(it.name)) }
        assertEquals(setOf("record5"), TraceRetentionPolicy.overBudget(bigRefs, big))
        assertEquals(emptySet<String>(), TraceRetentionPolicy.overBudget(
            listOf(TraceRetentionPolicy.Record("a", setOf(name)),
                TraceRetentionPolicy.Record("b", setOf(name))), listOf(row(1))))
    }
}
