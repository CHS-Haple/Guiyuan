package com.chaners.guiyuan.ui.navigation

import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavKey

@Serializable
internal sealed interface AppRoute : NavKey {
    @Serializable
    data object Home : AppRoute

    @Serializable
    data object Appearance : AppRoute

    @Serializable
    data object PreviewSandbox : AppRoute

    @Serializable
    data object About : AppRoute

    @Serializable
    data object ReleaseUpdates : AppRoute

    @Serializable
    data object Onboarding : AppRoute

    @Serializable
    data object PrivacyPolicy : AppRoute

    @Serializable
    data object TermsOfUse : AppRoute

    @Serializable
    data object AboutThirdParty : AppRoute

    @Serializable
    data object StaticScopes : AppRoute

    @Serializable
    data object Diagnostics : AppRoute

    @Serializable
    data object Debug : AppRoute

    @Serializable
    data object PerformanceTest : AppRoute

    @Serializable
    data object PerformanceHistory : AppRoute

    @Serializable
    data class PerformanceTask(val showResult: Boolean = false) : AppRoute
}
