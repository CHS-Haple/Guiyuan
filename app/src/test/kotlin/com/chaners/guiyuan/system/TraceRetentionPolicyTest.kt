package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TraceRetentionPolicyTest {
    private val now = 2_000_000_000L

    private fun row(id: Long, age: Long = 0L, bytes: Long = 1L) = TraceRetentionPolicy.Entry(
        id, "Guiyuan-Trace-20261206-2058-20261206-200800-12345678-abcd-4abc-8abc-123456789abc.perfetto-trace",
        now - age, bytes,
    )

    @Test
    fun exactNamespaceExcludesUserCopiesAndUncertainNames() {
        val generated = row(1)
        assertTrue(TraceRetentionPolicy.isManagedName(generated.name))
        assertFalse(TraceRetentionPolicy.isManagedName(generated.name.replace("Trace-", "Trace-Export-")))
        assertFalse(TraceRetentionPolicy.isManagedName(generated.name.replace(".perfetto-trace", " (1).perfetto-trace")))
        assertFalse(TraceRetentionPolicy.isManagedName("Guiyuan-Trace-test.perfetto-trace"))
        val invalid = listOf(generated.copy(bytes = 0), generated.copy(addedSeconds = 0),
            generated.copy(name = "user.perfetto-trace"))
        assertTrue(TraceRetentionPolicy.expired(invalid, now).isEmpty())
    }

    @Test
    fun ageCountAndByteLimitsKeepNewestAndProtectCurrent() {
        val policy = TraceRetentionPolicy
        val aged = row(1, policy.MAX_AGE_SECONDS + 1)
        val boundary = row(2, policy.MAX_AGE_SECONDS)
        assertEquals(listOf(aged), policy.expired(listOf(aged, boundary), now))
        val rows = (1L..21L).map { row(it, 21 - it) }
        assertEquals(listOf(1L), policy.expired(rows, now).map { it.id })
        val full = (1L..5L).map { row(it, 5 - it, 268_435_456L) }
        assertEquals(listOf(1L), policy.expired(full, now).map { it.id })
        assertEquals(listOf(2L), policy.expired(full, now, 1L).map { it.id })
        assertTrue(policy.expired(listOf(aged), now, aged.id).isEmpty())
    }
}
