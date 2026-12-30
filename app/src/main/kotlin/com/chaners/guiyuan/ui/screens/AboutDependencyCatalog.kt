package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.BuildConfig

// Catalog of direct dependencies and development tools, not a transitive-license inventory.
// Local source adaptations are attributed separately in third_party/NOTICE.md.
private const val APACHE_LICENSE_ID = "Apache-2.0"
private const val AOSP = "AOSP"
private const val ANDROIDX_RELEASES = "https://developer.android.com/jetpack/androidx/releases/"

internal data class AboutDependency(
    val name: String,
    val version: String?,
    val license: String,
    val maintainer: String,
    val upstreamUrl: String,
)

internal fun aboutRuntimeDependencies(miuixVersion: String): List<AboutDependency> =
    listOf(
        AboutDependency(
            name = "libxposed service",
            version = BuildConfig.LIBXPOSED_VERSION,
            license = APACHE_LICENSE_ID,
            maintainer = "libxposed",
            upstreamUrl = "https://github.com/libxposed/service",
        ),
        AboutDependency(
            name = "MIUIX",
            version = miuixVersion,
            license = APACHE_LICENSE_ID,
            maintainer = "compose-miuix-ui",
            upstreamUrl = "https://github.com/compose-miuix-ui/miuix",
        ),
        AboutDependency(
            name = "AndroidX Core",
            version = BuildConfig.ANDROIDX_CORE_VERSION,
            license = APACHE_LICENSE_ID,
            maintainer = AOSP,
            upstreamUrl = ANDROIDX_RELEASES + "core",
        ),
        AboutDependency(
            name = "AndroidX Activity Compose",
            version = BuildConfig.ACTIVITY_COMPOSE_VERSION,
            license = APACHE_LICENSE_ID,
            maintainer = AOSP,
            upstreamUrl = ANDROIDX_RELEASES + "activity",
        ),
        AboutDependency(
            name = "AndroidX Navigation Event Compose",
            version = BuildConfig.NAVIGATION_EVENT_COMPOSE_VERSION,
            license = APACHE_LICENSE_ID,
            maintainer = AOSP,
            upstreamUrl = ANDROIDX_RELEASES + "navigationevent",
        ),
        AboutDependency(
            name = "AndroidX DataStore Preferences",
            version = BuildConfig.DATASTORE_PREFERENCES_VERSION,
            license = APACHE_LICENSE_ID,
            maintainer = AOSP,
            upstreamUrl = ANDROIDX_RELEASES + "datastore",
        ),
        AboutDependency(
            name = "kotlinx.serialization",
            version = BuildConfig.KOTLINX_SERIALIZATION_CORE_VERSION,
            license = APACHE_LICENSE_ID,
            maintainer = "JetBrains",
            upstreamUrl = "https://github.com/Kotlin/kotlinx.serialization",
        ),
    )

internal fun aboutCompileDeps(): List<AboutDependency> =
    listOf(
        AboutDependency(
            name = "libxposed API",
            version = BuildConfig.LIBXPOSED_VERSION,
            license = APACHE_LICENSE_ID,
            maintainer = "libxposed",
            upstreamUrl = "https://github.com/libxposed/api",
        ),
    )

internal fun aboutDevDeps(): List<AboutDependency> =
    listOf(
        AboutDependency(
            name = "Gradle",
            version = BuildConfig.GRADLE_VERSION,
            license = APACHE_LICENSE_ID,
            maintainer = "Gradle",
            upstreamUrl = "https://github.com/gradle/gradle",
        ),
        AboutDependency(
            name = "Android Gradle Plugin",
            version = BuildConfig.AGP_VERSION,
            license = APACHE_LICENSE_ID,
            maintainer = AOSP,
            upstreamUrl = "https://developer.android.com/studio/build",
        ),
        AboutDependency(
            name = "Kotlin Gradle Plugins",
            version = BuildConfig.KOTLIN_PLUGIN_VERSION,
            license = APACHE_LICENSE_ID,
            maintainer = "JetBrains",
            upstreamUrl = "https://github.com/JetBrains/kotlin",
        ),
        AboutDependency(
            name = "JUnit 4",
            version = BuildConfig.JUNIT_VERSION,
            license = "EPL-1.0",
            maintainer = "junit-team",
            upstreamUrl = "https://github.com/junit-team/junit4",
        ),
        AboutDependency(
            name = "Robolectric",
            version = BuildConfig.ROBOLECTRIC_VERSION,
            license = "MIT",
            maintainer = "Robolectric",
            upstreamUrl = "https://github.com/robolectric/robolectric",
        ),
    )
