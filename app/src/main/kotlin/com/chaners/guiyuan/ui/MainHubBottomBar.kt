package com.chaners.guiyuan.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.settings.Appearance
import com.chaners.guiyuan.settings.NavContent
import com.chaners.guiyuan.ui.components.NavContentItem
import com.chaners.guiyuan.ui.components.NavContentDisplay
import com.chaners.guiyuan.ui.components.NavTouchActionBounds
import com.chaners.guiyuan.ui.components.NavTouchStripGeometry
import com.chaners.guiyuan.ui.components.NavTouchTrailingAction
import com.chaners.guiyuan.ui.components.liquid.LiquidNavBar
import com.chaners.guiyuan.ui.components.liquid.LiquidNavEntry
import com.chaners.guiyuan.ui.components.liquid.LiquidNavPressLink
import com.chaners.guiyuan.ui.components.liquid.LiquidNavSpec
import com.chaners.guiyuan.ui.components.liquid.liquidNavBottomInset
import com.chaners.guiyuan.ui.components.liquid.liquidNavEntrance
import com.chaners.guiyuan.ui.components.liquid.rememberLiquidNavEntranceState
import com.chaners.guiyuan.ui.components.measuredNavTouchExtension
import com.chaners.guiyuan.ui.components.navTouchExtension
import com.chaners.guiyuan.ui.components.navigationBottomPadding
import com.chaners.guiyuan.ui.glass.LiquidNavigationBarLayout
import com.chaners.guiyuan.ui.glass.blockVisualOnlyInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Stable app-owned margins shared by the two material variants. */
internal object HubBottomBarSpacing {
    val horizontal = 24.dp
    val top = 20.dp
}

/** Composition-scoped mount trigger used by both Glass and Liquid navigation surfaces. */
@Composable
private fun rememberBottomBarVisible(foreground: Boolean): Boolean {
    var visible by remember { mutableStateOf(false) }
    // Initial entry and each return from a secondary route use the same upstream show motion.
    LaunchedEffect(foreground) { visible = foreground }
    return visible
}

/** Shared destination and action ownership for bottom navigation and rails. */
internal data class HubNavigation(
    val appearance: Appearance,
    val dark: Boolean,
    val items: List<MainNavItem>,
    val pageSelection: HubPagerSelection,
    val navigationAction: NavigationAction?,
    val actionControls: NavigationActionControls,
    val foreground: Boolean,
)

// App-owned bottom-bar routing. Each surface keeps its native/MIUIX component and gesture owner.
@Composable
internal fun HubGlassBottomBar(
    bar: HubNavigation,
    navBackdrop: Backdrop,
) {
    val (appearance, dark, items, pageSelection, navigationAction, actionControls) = bar
    val selectedPage = pageSelection.selectedPage
    val barVisible = rememberBottomBarVisible(bar.foreground)
    val includeLabels = appearance.navContent == NavContent.IconAndText
    val glassItems = remember(items, includeLabels) {
        items.map { item ->
            GlassNavigationItem(
                icon = item.icon,
                label = item.label.takeIf { includeLabels },
                contentDescription = item.label,
            )
        }
    }
    val actionBounds = remember { NavTouchActionBounds() }
    val touchExtension = glassTouchExtension(bar, barVisible, actionBounds)
    GlassNavigationBar(
        items = glassItems,
        selectedIndex = selectedPage,
        onSelect = pageSelection::select,
        backdrop = navBackdrop,
        defaultWindowInsetsPadding = true,
        visible = barVisible,
        trailingAction = navigationAction?.let { action ->
            {
                NavigationTrailingAction(
                    action = action,
                    surface = NavigationActionSurface(
                        navBackdrop, null, dark, GlassNavigationBarDefaults.Height,
                    ),
                    controls = actionControls,
                    modifier = actionBounds.modifier(),
                )
            }
        },
        modifier = Modifier
            .padding(start = HubBottomBarSpacing.horizontal, end = HubBottomBarSpacing.horizontal, top = HubBottomBarSpacing.top)
            .then(touchExtension),
    )
}

/** Only Guiyuan's extra hit strip; MIUIX retains the navigation surface and motion. */
@Composable
private fun glassTouchExtension(bar: HubNavigation, visible: Boolean, actionBounds: NavTouchActionBounds): Modifier {
    // The published MIUIX bar owns drawing, dragging, item motion and show/hide transitions.
    // Only the extra bottom hit strip belongs to Guiyuan; it is outside the bar's capsule.
    return if (bar.appearance.navTouchExtension && visible) {
        val bottomPadding = navigationBottomPadding()
        Modifier.navTouchExtension(
            geometry = NavTouchStripGeometry(
                bottomPadding = bottomPadding,
                horizontalPadding = 0.dp,
                contentPadding = GlassNavigationBarDefaults.ContentPaddingHorizontal,
                itemCount = bar.items.size,
                rtl = LocalLayoutDirection.current == LayoutDirection.Rtl,
            ),
            onSelect = bar.pageSelection::select,
            trailing = bar.navigationAction?.let { action ->
                NavTouchTrailingAction(
                    width = GlassNavigationBarDefaults.Height + GlassNavigationBarDefaults.ActionSpacing,
                    size = GlassNavigationBarDefaults.Height,
                    onTap = bar.actionControls.callbackFor(action),
                )
            } ?: NavTouchTrailingAction(),
            actionBounds = actionBounds,
        )
    } else {
        Modifier
    }
}

@Composable
internal fun HubNativeBottomBar(
    bar: HubNavigation,
    glassNavigation: Boolean,
) {
    val (appearance, _, items, pageSelection) = bar
    NavigationBar(
        mode = if (glassNavigation && appearance.navContent == NavContent.IconOnly) {
            NavigationBarDisplayMode.IconOnly
        } else {
            NavigationBarDisplayMode.IconAndText
        },
    ) {
        items.forEachIndexed { index, item ->
            val selected = pageSelection.selectedPage == index
            NavigationBarItem(
                selected = selected,
                onClick = { pageSelection.select(index) },
                icon = item.icon,
                label = item.label,
            )
        }
    }
}

@Composable
internal fun HubLiquidBottomBar(
    bar: HubNavigation,
    liquidBackdrop: Backdrop,
) {
    val liquidBottomPadding = navigationBottomPadding()
    val (appearance, dark, _, _, navigationAction, actionControls) = bar
    val liquidPressLink = remember { LiquidNavPressLink() }
    val actionBounds = remember { NavTouchActionBounds() }
    val barVisible = rememberBottomBarVisible(bar.foreground)
    val entrance = rememberLiquidNavEntranceState(barVisible)
    val interactive = barVisible && entrance.shown
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.union(WindowInsets.navigationBars)
                        .only(WindowInsetsSides.Horizontal),
                )
                .then(
                    liquidTouchExtension(bar, liquidBottomPadding, barVisible, actionBounds) {
                        entrance.scale.value == 1f
                    },
                )
                .padding(
                    start = HubBottomBarSpacing.horizontal,
                    end = HubBottomBarSpacing.horizontal,
                    top = HubBottomBarSpacing.top,
                )
                .liquidNavBottomInset(liquidBottomPadding)
                .liquidNavEntrance(entrance)
                .then(
                    when {
                        interactive -> Modifier
                        entrance.shown -> Modifier.blockVisualOnlyInput()
                        else -> Modifier.clearAndSetSemantics { }
                    },
                ),
    ) {
        LiquidNavigationBarLayout(
            modifier = Modifier.fillMaxWidth(),
            interactionEnabled = interactive,
            shown = entrance.shown,
            trailingAction = navigationAction?.let { action ->
                {
                    NavigationTrailingAction(
                        action = action,
                        surface = NavigationActionSurface(
                            liquidBackdrop, appearance.liquidMode, dark, LiquidNavSpec.height,
                        ),
                        controls = actionControls,
                        pressLink = liquidPressLink,
                        modifier = actionBounds.modifier(),
                        interactive = interactive,
                    )
                }
            },
        ) { HubLiquidNavItems(bar, liquidBackdrop, liquidPressLink, interactive) }
    }
}

/** The liquid bar alone owns the MIUIX tab/press interaction subtree. */
@Composable
private fun HubLiquidNavItems(
    bar: HubNavigation,
    liquidBackdrop: Backdrop,
    liquidPressLink: LiquidNavPressLink,
    interactive: Boolean,
) {
    val (appearance, dark, items, pageSelection) = bar
    LiquidNavBar(
        selectedIndex = { pageSelection.selectedPage },
        onSelected = pageSelection::select,
        backdrop = liquidBackdrop,
        tabsCount = items.size,
        dark = dark,
        mode = appearance.liquidMode,
        pressLink = liquidPressLink,
        interactive = interactive,
    ) { tabInteractive ->
        items.forEachIndexed { index, item ->
            LiquidNavEntry(
                contentMode = appearance.navContent,
                selected = pageSelection.selectedPage == index,
                onClick = if (tabInteractive) ({ pageSelection.select(index) }) else null,
                item = item,
            )
        }
    }
}

/** The optional extended hit strip stays separate from MIUIX's visual/press owner. */
@Composable
private fun liquidTouchExtension(
    bar: HubNavigation, bottomPadding: Dp, visible: Boolean,
    actionBounds: NavTouchActionBounds, ready: () -> Boolean,
): Modifier {
    if (!bar.appearance.navTouchExtension || !visible) return Modifier
    val action = bar.navigationAction
    val actionSize = LiquidNavSpec.height
    return Modifier.navTouchExtension(
        geometry = NavTouchStripGeometry(
            bottomPadding = bottomPadding,
            horizontalPadding = HubBottomBarSpacing.horizontal,
            contentPadding = LiquidNavSpec.contentPadding,
            itemCount = bar.items.size,
            rtl = LocalLayoutDirection.current == LayoutDirection.Rtl,
        ),
        onSelect = bar.pageSelection::select,
        trailing = NavTouchTrailingAction(
            width = if (action != null) actionSize + GlassNavigationBarDefaults.ActionSpacing else 0.dp,
            size = if (action != null) actionSize else 0.dp,
            onTap = action?.let { bar.actionControls.callbackFor(it) },
        ),
        actionBounds = actionBounds,
        ready = ready,
    )
}

@Composable
internal fun HubFloatingBottomBar(
    bar: HubNavigation,
    navigationBarModifier: Modifier,
    navBackdrop: Backdrop?,
) {
    val (appearance, _, items, pageSelection) = bar
    val barBounds = remember(appearance.navStyle) {
        mutableStateOf<Rect?>(null)
    }
    val hostBounds = remember(appearance.navStyle) {
        mutableStateOf<Rect?>(null)
    }
    val itemBounds = remember(appearance.navStyle, items.size) {
        mutableStateListOf<Rect?>().apply {
            repeat(items.size) { add(null) }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .recordFloatingNavBounds(appearance.navTouchExtension, hostBounds)
            .then(
                if (appearance.navTouchExtension) {
                    Modifier.measuredNavTouchExtension(
                        hostBounds = hostBounds.value,
                        barBounds = barBounds.value,
                        itemBounds = itemBounds.toList(),
                        onSelect = pageSelection::select,
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        FloatingNavigationBar(
            modifier = navigationBarModifier.recordFloatingNavBounds(
                appearance.navTouchExtension, barBounds,
            ),
            color =
                if (navBackdrop != null) {
                    Color.Transparent
                } else {
                    MiuixTheme.colorScheme.surfaceContainer
                },
        ) {
            HubFloatingNavItems(bar, itemBounds)
        }
    }
}

/** Root/bar geometry shares one update policy; only changed layout publishes state. */
private fun Modifier.recordFloatingNavBounds(
    enabled: Boolean,
    bounds: MutableState<Rect?>,
): Modifier =
    then(
        if (enabled) {
            Modifier.onGloballyPositioned { coordinates ->
                val measured = coordinates.boundsInRoot()
                if (bounds.value != measured) bounds.value = measured
            }
        } else {
            Modifier
        },
    )

/** Measure each rendered tab using its actual MIUIX bounds, not a guessed hit width. */
@Composable
private fun HubFloatingNavItems(
    bar: HubNavigation,
    itemBounds: androidx.compose.runtime.snapshots.SnapshotStateList<Rect?>,
) {
    val (appearance, _, items, pageSelection) = bar
    items.forEachIndexed { index, item ->
        val selected = pageSelection.selectedPage == index
        NavContentItem(
            display = NavContentDisplay(appearance.navContent, selected, item),
            onClick = { pageSelection.select(index) },
            modifier = if (appearance.navTouchExtension) {
                Modifier.onGloballyPositioned { coordinates ->
                    val bounds = coordinates.boundsInRoot()
                    if (itemBounds[index] != bounds) itemBounds[index] = bounds
                }
            } else {
                Modifier
            },
        )
    }
}
