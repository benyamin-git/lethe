package dev.benyamin.lethe.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.benyamin.lethe.data.library.AudioFormat
import dev.benyamin.lethe.data.library.SongFilter
import dev.benyamin.lethe.data.library.SongSort
import dev.benyamin.lethe.data.library.TrackAvailability
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Remembers the Songs tab sort and filter between visits. Kept in the shared
 * settings DataStore so it survives process death without a second file.
 */
@Singleton
class LibraryViewPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    val songSort: Flow<SongSort> = dataStore.safeData().map { preferences ->
        SongSort.entries.firstOrNull { sort -> sort.name == preferences[SONG_SORT] }
            ?: SongSort.Title
    }

    val songFilter: Flow<SongFilter> = dataStore.safeData().map { preferences ->
        SongFilter(
            genre = preferences[FILTER_GENRE]?.takeIf { it.isNotBlank() },
            format = preferences[FILTER_FORMAT]?.let(AudioFormat::fromWire),
            availability = preferences[FILTER_AVAILABILITY]?.let { saved ->
                TrackAvailability.entries.firstOrNull { it.name == saved }
            },
        )
    }

    suspend fun setSongSort(sort: SongSort) {
        dataStore.edit { preferences -> preferences[SONG_SORT] = sort.name }
    }

    suspend fun setSongFilter(filter: SongFilter) {
        dataStore.edit { preferences ->
            preferences[FILTER_GENRE] = filter.genre.orEmpty()
            preferences[FILTER_FORMAT] = filter.format?.wireValue.orEmpty()
            preferences[FILTER_AVAILABILITY] = filter.availability?.name.orEmpty()
        }
    }

    private companion object {
        val SONG_SORT = stringPreferencesKey("library_song_sort")
        val FILTER_GENRE = stringPreferencesKey("library_filter_genre")
        val FILTER_FORMAT = stringPreferencesKey("library_filter_format")
        val FILTER_AVAILABILITY = stringPreferencesKey("library_filter_availability")
    }
}
