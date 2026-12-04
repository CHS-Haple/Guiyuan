package com.chaners.guiyuan.settings

import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigRestoreCancellationTest {
    @Test
    fun cancellationDuringRollbackTakesPriorityWithoutHidingTheWriteError() {
        val cause = IOException("feature write")
        val cancellation = CancellationException("cancelled during visual rollback")
        val thrown =
            assertThrows(CancellationException::class.java) {
                restoreBackupStores(
                    restoreVisual = { true },
                    restoreFeature = { throw cause },
                    rollbackVisual = { throw cancellation },
                    rollbackFeature = { true },
                )
            }
        assertTrue(thrown === cancellation)
        assertEquals(1, thrown.suppressed.size)
        assertTrue(thrown.suppressed[0] === cause)
    }

    @Test
    fun cancellationIsPropagatedAfterCompensation() {
        val cancellation = CancellationException("cancelled")
        var restored = false
        val thrown =
            assertThrows(CancellationException::class.java) {
                restoreBackupStores(
                    restoreVisual = { true },
                    restoreFeature = { throw cancellation },
                    rollbackVisual = { restored = true; true },
                    rollbackFeature = { true },
                )
            }
        assertTrue(thrown === cancellation)
        assertTrue(restored)
    }

    @Test
    fun writeCancellationRemainsPrimaryWhenBothCompensationsFail() {
        val cancellation = CancellationException("restore cancelled")
        val featureFailure = IOException("feature rollback")
        val visualFailure = CancellationException("visual rollback cancelled")
        val thrown = assertThrows(CancellationException::class.java) {
            restoreBackupStores(
                restoreVisual = { true },
                restoreFeature = { throw cancellation },
                rollbackVisual = { throw visualFailure },
                rollbackFeature = { throw featureFailure },
            )
        }
        assertTrue(thrown === cancellation)
        assertEquals(listOf(visualFailure), thrown.suppressed.toList())
        assertEquals(listOf(featureFailure), visualFailure.suppressed.toList())
    }
}
