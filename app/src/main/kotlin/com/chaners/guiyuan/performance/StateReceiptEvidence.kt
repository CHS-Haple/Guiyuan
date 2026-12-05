package com.chaners.guiyuan.performance

import kotlinx.serialization.Serializable

/** Completed, selected semantic state updates, not native Hook invocation counts. */
@Serializable
internal data class StateReceiptCount(val completed: Long, val published: Long) {
    fun valid(): Boolean = completed >= 0L && published in 0L..completed
}

@Serializable
internal data class StateReceiptEvidence(
    val battery: StateReceiptCount,
    val wifi: StateReceiptCount,
    val mobileSignal: StateReceiptCount,
) {
    fun valid(): Boolean = battery.valid() && wifi.valid() && mobileSignal.valid()

    fun encode(): String? = if (valid()) {
        listOf(battery.completed, battery.published, wifi.completed, wifi.published,
            mobileSignal.completed, mobileSignal.published).joinToString(",")
    } else null

    companion object {
        const val FIELD = "stateReceiptsV1"

        fun decode(raw: String?): StateReceiptEvidence? {
            if (raw == null || raw.length > 119) return null
            val fields = raw.split(',')
            if (fields.size != 6) return null
            val values = fields.map { it.toLongOrNull() ?: return null }
            return StateReceiptEvidence(
                StateReceiptCount(values[0], values[1]),
                StateReceiptCount(values[2], values[3]),
                StateReceiptCount(values[4], values[5]),
            ).takeIf { it.valid() }
        }
    }
}
