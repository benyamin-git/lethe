package dev.benyamin.lethe.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.SongFilter
import dev.benyamin.lethe.data.library.SongSort
import dev.benyamin.lethe.data.library.TrackAvailability
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryViewPreferencesTest {

    @Test
    fun defaultsAreTitleSortAndNoFilters() = runBlocking {
        val preferences = LibraryViewPreferences(FakeDataStore())

        assertEquals(SongSort.Title, preferences.songSort.first())
        assertEquals(SongFilter(), preferences.songFilter.first())
    }

    @Test
    fun sortAndFilterPersistAcrossInstances() = runBlocking {
        val store = FakeDataStore()

        LibraryViewPreferences(store).setSongSort(SongSort.Album)
        LibraryViewPreferences(store).setSongFilter(
            SongFilter(
                genre = "Rock",
                format = AudioFormat.Flac,
                availability = TrackAvailability.Excluded,
            ),
        )

        val restored = LibraryViewPreferences(store)
        assertEquals(SongSort.Album, restored.songSort.first())
        assertEquals(
            SongFilter(
                genre = "Rock",
                format = AudioFormat.Flac,
                availability = TrackAvailability.Excluded,
            ),
            restored.songFilter.first(),
        )
    }

    @Test
    fun clearingFiltersRestoresNulls() = runBlocking {
        val store = FakeDataStore()
        val preferences = LibraryViewPreferences(store)
        preferences.setSongFilter(SongFilter(genre = "Rock", format = AudioFormat.Mp3))

        preferences.setSongFilter(SongFilter())

        assertEquals(SongFilter(), preferences.songFilter.first())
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
