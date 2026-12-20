package dev.benyamin.lethe.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.toMutablePreferences
import dev.benyamin.lethe.data.download.DownloadFormat
import dev.benyamin.lethe.data.download.DownloadOptions
import dev.benyamin.lethe.ui.theme.Accent
import dev.benyamin.lethe.ui.theme.FontMode
import dev.benyamin.lethe.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {

    @Test
    fun defaultsAreSystemThemeIncompleteOnboardingAndPauseOnDisconnect() = runBlocking {
        val repository = SettingsRepository(FakeDataStore())

        assertEquals(ThemeMode.System, repository.theme.first())
        assertEquals(Accent.Blue, repository.accent.first())
        assertEquals(FontMode.App, repository.font.first())
        assertTrue(repository.glass.first())
        assertFalse(repository.onboardingCompleted.first())
        assertEquals(
            PlaybackSettings(
                pauseOnHeadphoneDisconnect = true,
                keepScreenOnInNowPlaying = false,
            ),
            repository.playback.first(),
        )
    }

    @Test
    fun themePersistsAcrossRepositoryInstances() = runBlocking {
        val store = FakeDataStore()

        SettingsRepository(store).setTheme(ThemeMode.Oled)

        assertEquals(ThemeMode.Oled, SettingsRepository(store).theme.first())
    }

    @Test
    fun fontAndGlassPersistAcrossRepositoryInstances() = runBlocking {
        val store = FakeDataStore()

        SettingsRepository(store).setFont(FontMode.System)
        SettingsRepository(store).setAccent(Accent.Rose)
        SettingsRepository(store).setGlass(false)

        val reopened = SettingsRepository(store)
        assertEquals(FontMode.System, reopened.font.first())
        assertEquals(Accent.Rose, reopened.accent.first())
        assertFalse(reopened.glass.first())
    }

    @Test
    fun playbackSwitchesPersistAcrossRepositoryInstances() = runBlocking {
        val store = FakeDataStore()
        val repository = SettingsRepository(store)

        repository.setPauseOnHeadphoneDisconnect(false)
        repository.setKeepScreenOnInNowPlaying(true)

        val persisted = SettingsRepository(store).playback.first()
        assertFalse(persisted.pauseOnHeadphoneDisconnect)
        assertTrue(persisted.keepScreenOnInNowPlaying)
    }

    @Test
    fun completingOnboardingPersists() = runBlocking {
        val store = FakeDataStore()

        SettingsRepository(store).completeOnboarding()

        assertTrue(SettingsRepository(store).onboardingCompleted.first())
    }

    @Test
    fun downloadOptionsDefaultToMp3WithEmbeddingAndPersist() = runBlocking {
        val store = FakeDataStore()
        val repository = SettingsRepository(store)

        assertEquals(DownloadOptions(), repository.downloadOptions.first())

        repository.setDownloadOptions(
            DownloadOptions(format = DownloadFormat.Opus, embedTags = false),
        )

        assertEquals(
            DownloadOptions(format = DownloadFormat.Opus, embedTags = false),
            SettingsRepository(store).downloadOptions.first(),
        )
    }

    @Test
    fun unknownDownloadFormatFallsBackToMp3() = runBlocking {
        val store = FakeDataStore()
        store.updateData { preferences ->
            preferences.toMutablePreferences().apply {
                this[stringPreferencesKey("download_format")] = "bogus"
            }
        }

        assertEquals(DownloadFormat.Mp3, SettingsRepository(store).downloadOptions.first().format)
    }

    private class FakeDataStore : DataStore<Preferences> {

        private val state = MutableStateFlow<Preferences>(emptyPreferences())

        override val data: Flow<Preferences> = state

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }
}
