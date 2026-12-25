package com.chaners.guiyuan.ui.components.liquid

import androidx.compose.foundation.focusable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.chaners.guiyuan.ui.glass.navigationTabActivation

/**
 * A single accessibility/keyboard contract for horizontal and vertical Liquid tabs.
 * The parent Liquid surface alone owns pointer gestures.
 */
internal fun Modifier.liquidNavTabInput(
    selected: Boolean,
    interactive: Boolean,
    onActivate: () -> Unit,
): Modifier = then(
    if (!interactive) {
        Modifier.clearAndSetSemantics {}
    } else {
        Modifier.navigationTabActivation(
            selected = selected,
            description = null,
            onActivate = onActivate,
        ).focusable()
    },
)
