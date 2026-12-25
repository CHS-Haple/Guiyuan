package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.RuntimeEnv
import com.chaners.guiyuan.ui.screens.about.GyBgEffect
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

@Composable
internal fun AboutScreen(
    onBack: () -> Unit,
    actions: AboutPageActions,
) {
    val context = LocalContext.current
    val app = remember(context.applicationContext) {
        context.applicationContext as GyApplication
    }
    val xposedStatus by app.xposedStatus.collectAsState()
    val releaseCheck = rememberAboutReleaseCheck(app)
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val scroll = rememberAboutScrollState()
    // Match the upstream About page title reveal; hero motion remains scroll-driven.
    val titleAlpha by animateFloatAsState(
        targetValue = if (scroll.progress >= 0.45f) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "aboutTitleAlpha",
    )
    val backdrop = rememberLayerBackdrop()
    val blur = remember { isRuntimeShaderSupported() }
    val logoBlend = rememberBrandLogoBlend()
    val ripple = rememberBrandMarkMotion()
    val heroBlur = remember(blur, backdrop, logoBlend) { aboutHeroBlur(backdrop.takeIf { blur }, logoBlend) }
    val env by produceState(initialValue = RuntimeEnv.basic(), key1 = context.applicationContext) {
        value = RuntimeEnv.resolve(context.applicationContext)
    }
    SettingsPage(
        title = stringResource(R.string.about_title),
        onBack = onBack,
        columnState = scroll.scroll,
        keepCompactTitle = true,
        titleAlpha = titleAlpha,
        background = { padding ->
            GyBgEffect(
                playing = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
                    scroll.visible && scroll.progress < 1f,
                bgModifier = if (blur) Modifier.layerBackdrop(backdrop) else Modifier,
                alpha = { 1f - scroll.progress },
            )
            AboutHeroRipple(padding.calculateTopPadding(), ripple, scroll.collapse.third, heroBlur)
        },
        foreground = { padding -> AboutHeroForeground(scroll, padding, heroBlur, ripple) },
        overlay = {
            ReleaseUpdateSheet(
                result = releaseCheck.result,
                cachedRelease = releaseCheck.updates.lastKnownRelease,
                show = releaseCheck.visible,
                onDismiss = releaseCheck::dismiss,
                onRetry = releaseCheck::start,
            )
        },
        scrollContent = { padding ->
            AboutPageItems(scroll, padding) {
                AboutPageContent(env, xposedStatus, actions) {
                    AboutReleaseCheckPreference(releaseCheck)
                }
            }
        },
    )
}
