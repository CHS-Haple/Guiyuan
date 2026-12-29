// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.chaners.guiyuan.ui.glass

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults

/** MIUIX's glassBarWindowInsets is internal; share its public inset policy with the local rail. */
@Composable
internal fun glassWindowInsets(): WindowInsets {
    val bars = WindowInsets.systemBars
    val caption = WindowInsets.captionBar
    val cutout = WindowInsets.displayCutout
    return remember(bars, caption, cutout) { bars.union(caption).union(cutout) }
}

internal fun WindowInsets.glassBarInsets(): WindowInsets =
    union(WindowInsets(top = GlassNavigationRailDefaults.MinTopInset))

internal fun WindowInsets.glassRailInsets(): WindowInsets =
    glassBarInsets().union(WindowInsets(bottom = GlassNavigationRailDefaults.Margin))
