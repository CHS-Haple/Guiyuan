package com.chaners.guiyuan.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelLocationEvidenceTest {
    @Test
    fun validatesPerSurfaceBoundsAndMultipleChangedFields() {
        val fields = MutableList(ModelSurface.entries.size * ModelField.entries.size) { 0L }
        fields[ModelField.BATTERY.ordinal] = 2L
        fields[ModelField.NETWORK_ACTIVITY.ordinal] = 2L
        fields[ModelField.INITIAL.ordinal + ModelField.entries.size * ModelSurface.KEYGUARD.ordinal] = 1L
        val evidence = ModelLocationEvidence(listOf(2L, 0L, 1L, 0L), fields)
        assertEquals(evidence, ModelLocationEvidence.decode(evidence.encode(3), 3))
        assertEquals(evidence, ModelLocationEvidence.decode(evidence.encode(4), 4))
        assertNull(ModelLocationEvidence.decode(evidence.encode(3), 2))
        assertNull(ModelLocationEvidence.decode("malformed", 3))
        assertNull(ModelLocationEvidence.decode(null, 3))
        assertNull(ModelLocationEvidence.decode(evidence.encode(3)?.replaceFirst("2,0,1,0", "2,-1,1,0"), 3))
    }

    @Test
    fun rejectsSurfaceCountsWithoutEnoughFieldReceipts() {
        val fields = MutableList(ModelSurface.entries.size * ModelField.entries.size) { 0L }
        fields[ModelField.BATTERY.ordinal] = 1L
        val incomplete = ModelLocationEvidence(listOf(2L, 0L, 0L, 0L), fields)
        assertNull(incomplete.encode(2))
        fields[ModelField.CENTER.ordinal] = 1L
        val complete = incomplete.copy(fieldCounts = fields)
        assertEquals(complete, ModelLocationEvidence.decode(complete.encode(2), 2))
    }

    @Test
    fun distinguishesNoObservedChangesFromMissingEvidence() {
        val zero = ModelLocationEvidence(
            List(ModelSurface.entries.size) { 0L },
            List(ModelSurface.entries.size * ModelField.entries.size) { 0L },
        )
        assertEquals(zero, ModelLocationEvidence.decode(zero.encode(0), 0))
    }
}
