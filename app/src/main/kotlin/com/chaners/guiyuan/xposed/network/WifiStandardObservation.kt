package com.chaners.guiyuan.xposed.network

import java.lang.ref.WeakReference
import com.chaners.guiyuan.settings.FontSelection

/**
 * One native Home flow is the owner of the standard observation. A receipt from
 * another location, an old binding or a suspended coroutine is not a value.
 * Keep the pre-filter and actual filtered observations independent: the native
 * StateFlow may suppress changes between Wi-Fi 4 and 5.
 */
internal class WifiStandardObservation {
    private var owner: WeakReference<Any>? = null
    // Native production may run before Home is attached. Keep only a weak
    // receipt and consume it exclusively for the identical Home flow.
    private var pendingOwner: WeakReference<Any>? = null
    private var pendingRaw: Int? = null
    private var state = WifiStandardState()

    @Synchronized
    fun bind(flow: Any?, filtered: Int?): WifiStandardState? {
        if (flow != null && owner?.get() === flow) return null
        val raw = pendingRaw.takeIf { flow != null && pendingOwner?.get() === flow }
        pendingOwner = null
        pendingRaw = null
        owner = flow?.let { WeakReference(it) }
        state = WifiStandardState(system = filtered.takeIf { flow != null }, raw = raw)
        return state
    }

    // Re-read the current native filtered value and layout at existing native events.
    // A missing layout observation on detach does not erase a valid same-owner style.
    @Synchronized
    fun seed(
        flow: Any?, filtered: Int?, style: WifiStandardTextStyle?, selection: FontSelection? = null,
    ): WifiStandardState {
        bind(flow, filtered)
        if (flow != null && owner?.get() === flow) {
            val observed = style ?: state.style
            state = state.copy(
                system = filtered ?: state.system,
                style = if (selection == null) observed else observed?.withSelection(selection),
            )
        }
        return state
    }

    @Synchronized
    fun transferableRaw(flow: Any?): Int? =
        state.raw.takeIf { flow != null && owner?.get() === flow }

    @Synchronized
    fun restoreRaw(flow: Any?, raw: Int?, filtered: Int?) {
        if (flow == null || raw == null || WifiStandardState.nativeValue(raw) == null) return
        // The pinned native map suppresses 4/5; a different live filtered value invalidates the receipt.
        if (filtered == null || (if (raw >= 6) raw else 0) != filtered) return
        if (owner?.get() === flow && state.raw != null) return
        if (pendingOwner?.get() === flow && pendingRaw != null) return
        bind(flow, filtered)
        state = state.copy(raw = raw)
    }

    @Synchronized
    fun clearRaw() {
        pendingOwner = null
        pendingRaw = null
        state = state.copy(raw = null, system = null)
    }

    @Synchronized
    fun raw(flow: Any?, value: Int): WifiStandardState? {
        val raw = WifiStandardState.nativeValue(value) ?: return null
        if (flow != null && owner?.get() == null) {
            pendingOwner = WeakReference(flow)
            pendingRaw = raw
            return null
        }
        return update(flow) { it.copy(raw = raw) }
    }

    @Synchronized
    fun filtered(flow: Any?, value: Int): WifiStandardState? =
        update(flow) { it.copy(system = WifiStandardState.nativeValue(value)) }

    private inline fun update(flow: Any?, transform: (WifiStandardState) -> WifiStandardState): WifiStandardState? {
        if (flow == null || owner?.get() !== flow) return null
        val next = transform(state)
        if (next == state) return null
        state = next
        return next
    }
}
