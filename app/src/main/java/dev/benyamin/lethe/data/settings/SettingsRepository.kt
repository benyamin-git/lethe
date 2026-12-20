package dev.benyamin.lethe.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.benyamin.lethe.data.download.DownloadFormat
import dev.benyamin.lethe.data.download.DownloadOptions
import dev.benyamin.lethe.ui.theme.Accent
import dev.benyamin.lethe.ui.theme.FontMode
import dev.benyamin.lethe.ui.theme.ThemeMode
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class PlaybackSettings(
    val pauseOnHeadphoneDisconnect: Boolean = true,
    val keepScreenOnInNowPlaying: Boolean = false,
)

@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : ThemeRepository, OnboardingRepository {

    override val theme: Flow<ThemeMode> = dataStore.safeData().map { preferences ->
        ThemeMode.entries.firstOrNull { mode -> mode.name == preferences[THEME] }
            ?: ThemeMode.System
    }

    override suspend fun setTheme(mode: ThemeMode) {
        dataStore.edit { preferences -> preferences[THEME] = mode.name }
    }

    override val accent: Flow<Accent> = dataStore.safeData().map { preferences ->
        Accent.entries.firstOrNull { accent -> accent.name == preferences[ACCENT] }
            ?: Accent.Blue
    }

    override suspend fun setAccent(accent: Accent) {
        dataStore.edit { preferences -> preferences[ACCENT] = accent.name }
    }

    override val font: Flow<FontMode> = dataStore.safeData().map { preferences ->
        FontMode.entries.firstOrNull { mode -> mode.name == preferences[FONT] }
            ?: FontMode.App
    }

    override suspend fun setFont(mode: FontMode) {
        dataStore.edit { preferences -> preferences[FONT] = mode.name }
    }

    override val glass: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[GLASS] ?: true
    }

    override suspend fun setGlass(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[GLASS] = enabled }
    }

    override val onboardingCompleted: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[ONBOARDING_COMPLETED] ?: false
    }

    override suspend fun completeOnboarding() {
        dataStore.edit { preferences -> preferences[ONBOARDING_COMPLETED] = true }
    }

    val playback: Flow<PlaybackSettings> = dataStore.safeData().map { preferences ->
        PlaybackSettings(
            pauseOnHeadphoneDisconnect = preferences[PAUSE_ON_HEADPHONE_DISCONNECT] ?: true,
            keepScreenOnInNowPlaying = preferences[KEEP_SCREEN_ON_IN_NOW_PLAYING] ?: false,
        )
    }

    suspend fun setPauseOnHeadphoneDisconnect(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[PAUSE_ON_HEADPHONE_DISCONNECT] = enabled }
    }

    suspend fun setKeepScreenOnInNowPlaying(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[KEEP_SCREEN_ON_IN_NOW_PLAYING] = enabled }
    }

    val networkPolicy: Flow<NetworkPolicy> = dataStore.safeData().map { preferences ->
        NetworkPolicy(
            allowMetered = preferences[NETWORK_ALLOW_METERED] ?: false,
            allowRoaming = preferences[NETWORK_ALLOW_ROAMING] ?: false,
        )
    }

    suspend fun setNetworkPolicy(policy: NetworkPolicy) {
        dataStore.edit { preferences ->
            preferences[NETWORK_ALLOW_METERED] = policy.allowMetered
            preferences[NETWORK_ALLOW_ROAMING] = policy.allowRoaming
        }
    }

    val downloadOptions: Flow<DownloadOptions> = dataStore.safeData().map { preferences ->
        DownloadOptions(
            format = DownloadFormat.fromWire(preferences[DOWNLOAD_FORMAT])
                ?: DownloadFormat.Mp3,
            embedTags = preferences[DOWNLOAD_EMBED_TAGS] ?: true,
        )
    }

    suspend fun setDownloadOptions(options: DownloadOptions) {
        dataStore.edit { preferences ->
            preferences[DOWNLOAD_FORMAT] = options.format.wireName
            preferences[DOWNLOAD_EMBED_TAGS] = options.embedTags
        }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val ACCENT = stringPreferencesKey("accent")
        val FONT = stringPreferencesKey("font")
        val GLASS = booleanPreferencesKey("glass_surfaces")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val PAUSE_ON_HEADPHONE_DISCONNECT = booleanPreferencesKey("pause_on_headphone_disconnect")
        val KEEP_SCREEN_ON_IN_NOW_PLAYING = booleanPreferencesKey("keep_screen_on_in_now_playing")
        val NETWORK_ALLOW_METERED = booleanPreferencesKey("network_allow_metered")
        val NETWORK_ALLOW_ROAMING = booleanPreferencesKey("network_allow_roaming")
        val DOWNLOAD_FORMAT = stringPreferencesKey("download_format")
        val DOWNLOAD_EMBED_TAGS = booleanPreferencesKey("download_embed_tags")
    }
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
)

@Module
@InstallIn(SingletonComponent::class)
object SettingsDataModule {

    @Provides
    @Singleton
    fun provideSettingsDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = context.settingsDataStore
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SettingsBindingModule {

    @Binds
    @Singleton
    abstract fun bindThemeRepository(repository: SettingsRepository): ThemeRepository

    @Binds
    @Singleton
    abstract fun bindOnboardingRepository(repository: SettingsRepository): OnboardingRepository

    @Binds
    @Singleton
    abstract fun bindTransferGate(gate: NetworkPolicyGate): TransferGate
}
