package com.chaners.guiyuan.xposed

import android.app.Application
import android.widget.LinearLayout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class HomeReservationClipLeaseTest {
    private fun group() = LinearLayout(RuntimeEnvironment.getApplication()).apply {
        clipChildren = false
        clipToPadding = true
    }

    @Test
    fun reservationKeepsNativeDrawingUnclippedAndRestoresOriginalFlag() {
        val group = group()
        val lease = HomeReservationClipLease()
        assertTrue(lease.acquire(group))
        group.setPaddingRelative(0, 0, 105, 0)
        assertTrue(lease.owned)
        assertFalse(group.clipToPadding)
        assertFalse(group.clipChildren)
        assertTrue(lease.acquire(group))
        group.setPaddingRelative(0, 0, 0, 0)
        assertTrue(lease.release(group))
        assertTrue(group.clipToPadding)
        assertFalse(group.clipChildren)
        assertFalse(lease.owned)
    }

    @Test
    fun alreadyUnclippedNativeGroupIsNotOwnedOrRestored() {
        val group = group().apply { clipToPadding = false }
        val lease = HomeReservationClipLease()
        assertTrue(lease.acquire(group))
        assertFalse(lease.owned)
        assertTrue(lease.release(group))
        assertFalse(group.clipToPadding)
    }

    @Test
    fun conflictingNativeWriteIsNotOverwritten() {
        val group = group()
        val lease = HomeReservationClipLease()
        assertTrue(lease.acquire(group))
        group.clipToPadding = true
        assertFalse(lease.acquire(group))
        assertTrue(group.clipToPadding)
        assertTrue(lease.release(group))
        assertFalse(lease.owned)
        assertTrue(group.clipToPadding)
    }
}
