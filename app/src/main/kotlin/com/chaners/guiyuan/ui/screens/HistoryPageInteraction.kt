package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chaners.guiyuan.system.PerformanceHistoryState
import com.chaners.guiyuan.system.PerformanceResultSnapshot

/** Retain the payload until the upstream overlay completes its dismissal animation. */
internal class HistoryOverlay<T> {
    var value by mutableStateOf<T?>(null)
        private set
    var visible by mutableStateOf(false)
        private set

    fun open(value: T) {
        this.value = value
        visible = true
    }

    fun dismiss() {
        visible = false
    }

    fun finishDismiss() {
        if (!visible) value = null
    }
}

internal class HistoryPageInteraction {
    var filter by mutableStateOf(HistoryFilter())
    var checked by mutableStateOf(emptySet<String>())
    val details = HistoryOverlay<PerformanceResultSnapshot>()
    val deletion = HistoryOverlay<HistoryDeletion>()
    val comparison = HistoryOverlay<com.chaners.guiyuan.system.PerformanceHistoryComparison>()
    private var pendingDetailDeletion: String? = null

    fun exitSelection(onSelectingChange: (Boolean) -> Unit) {
        onSelectingChange(false)
        checked = emptySet()
    }

    fun toggleRecord(id: String, view: HistoryPageView) {
        if (!view.manageable || id !in view.visibleIds) return
        checked = if (id in view.chosen) view.chosen - id else view.chosen + id
    }

    fun selectRecord(id: String, view: HistoryPageView, onSelectingChange: (Boolean) -> Unit) {
        if (!view.manageable || view.selecting || id !in view.visibleIds) return
        checked = setOf(id)
        onSelectingChange(true)
    }

    fun deleteFromDetails(id: String, view: HistoryPageView) {
        if (!view.manageable || !details.visible || details.value?.id != id) return
        pendingDetailDeletion = id
        details.dismiss()
    }

    fun deliverDetailDeletion(manageable: Boolean) {
        val id = pendingDetailDeletion ?: return
        pendingDetailDeletion = null
        requestDelete(HistoryDeletion(setOf(id)), manageable)
    }

    fun requestDelete(request: HistoryDeletion, manageable: Boolean) {
        if (manageable && deletion.value == null) deletion.open(request)
    }

    fun manage(command: HistoryManagementCommand, view: HistoryPageView, onSelectingChange: (Boolean) -> Unit) {
        when (command) {
            HistoryManagementCommand.SELECT -> { checked = emptySet(); onSelectingChange(true) }
            HistoryManagementCommand.CLEAR -> requestDelete(HistoryDeletion(emptySet(), all = true), view.manageable)
        }
    }
}

internal class HistoryPageView(
    val history: PerformanceHistoryState,
    val selecting: Boolean,
    val historyBusy: Boolean,
    busy: Boolean,
    interaction: HistoryPageInteraction,
) {
    val manageable = history.loaded && !busy && !historyBusy
    val records = history.records
    val visible = interaction.filter.visible(records)
    val visibleIds = visible.mapTo(mutableSetOf()) { it.id }
    val chosen = interaction.checked.intersect(visibleIds)
}
