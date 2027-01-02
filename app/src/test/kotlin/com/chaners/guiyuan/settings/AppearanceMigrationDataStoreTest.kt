package com.chaners.guiyuan.settings

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesFileSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class AppearanceMigrationDataStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val theme = stringPreferencesKey("theme_mode")
    private val dynamic = booleanPreferencesKey("dynamic_color_enabled")
    private val style = stringPreferencesKey("floating_navigation_style")
    private val content = stringPreferencesKey("floating_navigation_content")
    private val liquidContent = stringPreferencesKey("floating_navigation_liquid_content")

    @Test
    fun firstWritePreservesLegacyThemeAndActiveStyleContent() = runBlocking {
        val file = folder.newFile("legacy.preferences_pb")
        val old = mutablePreferencesOf(
            theme to "Dynamic",
            style to NavStyle.Liquid.name,
            content to NavContent.IconOnly.name,
            liquidContent to NavContent.IconAndText.name,
        )
        file.outputStream().use { PreferencesFileSerializer.writeTo(old, it) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(
                migrations = listOf(AppearanceMigration),
                scope = scope,
            ) { file }
            store.edit { prefs ->
                prefs[theme] = ThemeMode.Dark.name
                prefs[style] = NavStyle.Glass.name
            }
            val stored = store.data.first()

            assertEquals(ThemeMode.Dark, readAppearance(stored).theme)
            assertEquals(true, stored[dynamic])
            assertEquals(NavStyle.Glass.name, stored[style])
            assertEquals(NavContent.IconAndText.name, stored[content])
            assertEquals(null, stored[liquidContent])
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }

    @Test
    fun freshInstallDefaultsAreWrittenBeforeAnyOtherChoice() = runBlocking {
        val file = folder.root.resolve("fresh.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(
                migrations = listOf(AppearanceMigration),
                scope = scope,
            ) { file }
            store.edit { it[theme] = ThemeMode.Dark.name }
            val stored: Preferences = store.data.first()

            assertEquals(Appearance(theme = ThemeMode.Dark), readAppearance(stored))
            assertEquals(NavContent.IconAndText.name, stored[content])
        } finally {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
    }
}
