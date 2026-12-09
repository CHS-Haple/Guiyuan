package com.chaners.guiyuan.xposed

/** Only receipts from a completed native layout are eligible for the next drawn frame. */
internal class HomeLayoutMoveReceipt {
    private var depth = 0
    private var observed: Boolean? = null
    private var ambiguous = false
    private var pending: Boolean? = null

    val hasDecision: Boolean get() = pending != null

    fun <T> observeLayout(block: () -> T): T {
        if (depth == 0) {
            observed = null
            ambiguous = false
            pending = null
        } else {
            ambiguous = true
        }
        depth++
        var completed = false
        try {
            return block().also { completed = true }
        } finally {
            depth--
            if (!completed) ambiguous = true
            if (depth == 0) pending = observed.takeUnless { ambiguous }
        }
    }

    fun record(allowed: Boolean) {
        if (depth == 0) return
        if (observed != null) ambiguous = true
        observed = allowed
    }

    fun take(): Boolean? = pending.also { pending = null }

    fun clear() {
        observed = null
        pending = null
        ambiguous = true
    }
}

internal object HomeLayoutMovePolicy {
    /** Preserve current visual position across a new logical anchor.
     *  Host ancestor transforms remain inherited, not compensated a second time.
     */
    fun correction(oldLeft: Int, newLeft: Int, oldHostLeft: Int, newHostLeft: Int): Float =
        (oldHostLeft.toFloat() + oldLeft) - (newHostLeft.toFloat() + newLeft)
}
