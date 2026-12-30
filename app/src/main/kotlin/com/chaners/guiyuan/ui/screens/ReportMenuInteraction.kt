package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Menu input, exit animation and deferred user action share one owner. */
internal class ReportMenuInteraction {
    val mounted = mutableStateOf(false)
    var expanded by mutableStateOf(false)
        private set
    var opened by mutableStateOf(false)
        private set
    private var pending: (() -> Unit)? = null

    fun requestOpen(): Boolean {
        if (mounted.value) {
            // Reverse a simple dismissal, but never discard a committed selection.
            if (!opened || expanded || pending != null) return false
            expanded = true
            return true
        }
        mounted.value = true
        return true
    }

    fun show() {
        if (!mounted.value || opened) return
        opened = true
        expanded = true
    }

    fun select(action: () -> Unit) {
        if (!expanded || pending != null) return
        pending = action
        dismiss()
    }

    fun dismiss() {
        expanded = false
    }

    fun finishDismiss() {
        if (!mounted.value || !opened || expanded) return
        val action = pending
        retire()
        action?.invoke()
    }

    fun retire() {
        pending = null
        expanded = false
        opened = false
        mounted.value = false
    }
}
