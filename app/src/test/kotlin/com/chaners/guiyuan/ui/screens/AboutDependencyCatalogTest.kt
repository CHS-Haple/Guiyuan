package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutDependencyCatalogTest {
    @Test
    fun sectionsRetainIndependentDependencyOrderAndBuildVersions() {
        val runtime = aboutRuntimeDependencies("miuix-review-version")
        assertEquals(
            listOf(
                "libxposed service",
                "MIUIX",
                "AndroidX Core",
                "AndroidX Activity Compose",
                "AndroidX Navigation Event Compose",
                "AndroidX DataStore Preferences",
                "kotlinx.serialization",
            ),
            runtime.map { it.name },
        )
        assertEquals(
            listOf(
                BuildConfig.LIBXPOSED_VERSION,
                "miuix-review-version",
                BuildConfig.ANDROIDX_CORE_VERSION,
                BuildConfig.ACTIVITY_COMPOSE_VERSION,
                BuildConfig.NAVIGATION_EVENT_COMPOSE_VERSION,
                BuildConfig.DATASTORE_PREFERENCES_VERSION,
                BuildConfig.KOTLINX_SERIALIZATION_CORE_VERSION,
            ),
            runtime.map { it.version },
        )
        val compile = aboutCompileDeps().single()
        assertEquals("libxposed API", compile.name)
        assertEquals(BuildConfig.LIBXPOSED_VERSION, compile.version)
        val development = aboutDevDeps()
        assertEquals(
            listOf("Gradle", "Android Gradle Plugin", "Kotlin Gradle Plugins", "JUnit 4", "Robolectric"),
            development.map { it.name },
        )
        assertEquals(
            listOf(
                BuildConfig.GRADLE_VERSION, BuildConfig.AGP_VERSION, BuildConfig.KOTLIN_PLUGIN_VERSION,
                BuildConfig.JUNIT_VERSION, BuildConfig.ROBOLECTRIC_VERSION,
            ),
            development.map { it.version },
        )
    }

    @Test
    fun disclosedDependenciesHaveSourceLinksAndDeclaredLicense() {
        val dependencies = aboutRuntimeDependencies(BuildConfig.MIUIX_VERSION) +
            aboutCompileDeps() + aboutDevDeps()
        assertEquals(13, dependencies.size)
        assertEquals(dependencies.size, dependencies.map { it.name }.distinct().size)
        assertTrue(dependencies.all {
            it.upstreamUrl.startsWith("https://github.com/") ||
                it.upstreamUrl.startsWith("https://developer.android.com/")
        })
        assertTrue(dependencies.all { it.name.isNotBlank() && it.maintainer.isNotBlank() })
        assertTrue(dependencies.all { it.license.isNotBlank() && !it.version.isNullOrBlank() })
        assertEquals("EPL-1.0", dependencies.single { it.name == "JUnit 4" }.license)
        assertEquals("MIT", dependencies.single { it.name == "Robolectric" }.license)
        assertTrue(dependencies.filterNot { it.name in listOf("JUnit 4", "Robolectric") }
            .all { it.license == "Apache-2.0" })
    }

    @Test
    fun androidAndKotlinEntriesUseTheirPublishedProjectAttribution() {
        val runtime = aboutRuntimeDependencies(BuildConfig.MIUIX_VERSION)
        val android = runtime.filter { it.name.startsWith("AndroidX ") }
        assertEquals(
            listOf("core", "activity", "navigationevent", "datastore").map {
                "https://developer.android.com/jetpack/androidx/releases/$it"
            },
            android.map { it.upstreamUrl },
        )
        assertTrue(android.all { it.maintainer == "AOSP" })
        assertEquals("JetBrains", runtime.single { it.name == "kotlinx.serialization" }.maintainer)
        val agp = aboutDevDeps().single { it.name == "Android Gradle Plugin" }
        assertEquals("https://developer.android.com/studio/build", agp.upstreamUrl)
        assertEquals("AOSP", agp.maintainer)
        assertEquals("JetBrains", aboutDevDeps().single { it.name == "Kotlin Gradle Plugins" }.maintainer)
    }
}
