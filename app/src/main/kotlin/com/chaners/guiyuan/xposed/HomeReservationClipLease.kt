package com.chaners.guiyuan.xposed

import android.view.ViewGroup

/**
 * Home's native zero-padding peer row is unclipped until Guiyuan adds a
 * measurement-only end reservation. Preserve that original drawing contract
 * without changing native peer layout, clipBounds, or animation properties.
 * The presentation session owns this receipt together with its padding lease.
 */
internal class HomeReservationClipLease {
    var owned: Boolean = false
        private set

    fun acquire(group: ViewGroup): Boolean {
        if (owned) return !group.clipToPadding
        // A native false value is already correct; do not claim or restore it.
        if (!group.clipToPadding) return true
        // Record before a setter can fail after mutation.
        owned = true
        group.clipToPadding = false
        return !group.clipToPadding
    }

    fun release(group: ViewGroup?): Boolean {
        if (!owned) return true
        // A collected target has no live property to restore.
        if (group == null) {
            owned = false
            return true
        }
        // A native writer may already have restored the original value.
        if (!group.clipToPadding) group.clipToPadding = true
        if (!group.clipToPadding) return false
        owned = false
        return true
    }
}
