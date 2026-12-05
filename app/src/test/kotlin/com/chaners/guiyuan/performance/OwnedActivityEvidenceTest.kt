package com.chaners.guiyuan.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwnedActivityEvidenceTest {
    @Test
    fun wireRequiresExactNonnegativeReceiptCounts() {
        val counts = List(OwnedActivityEvent.entries.size) { it.toLong() }
        val evidence = OwnedActivityEvidence(counts)
        val wire = requireNotNull(evidence.encode())
        assertEquals(evidence, OwnedActivityEvidence.decode(wire))
        assertNull(OwnedActivityEvidence.decode(null))
        assertNull(OwnedActivityEvidence.decode(wire + ",0"))
        assertNull(OwnedActivityEvidence.decode("-1" + wire.substring(1)))
    }
}
