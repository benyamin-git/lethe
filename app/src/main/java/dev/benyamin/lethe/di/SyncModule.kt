package dev.benyamin.lethe.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.benyamin.lethe.data.sync.AuthInterceptor
import dev.benyamin.lethe.data.sync.HttpSyncApi
import dev.benyamin.lethe.data.sync.KeystoreTokenStore
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.SyncApi
import dev.benyamin.lethe.data.sync.TokenStore
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SyncDataStore

private val Context.syncDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sync",
)

@Module
@InstallIn(SingletonComponent::class)
object SyncModule {

    @Provides
    @Singleton
    @SyncDataStore
    fun provideSyncDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = context.syncDataStore

    @Provides
    @Singleton
    fun provideSyncJson(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    fun provideSyncClient(tokenStore: KeystoreTokenStore): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .addInterceptor(AuthInterceptor(tokenStore))
            .build()

    @Provides
    @Singleton
    fun provideSyncApi(
        client: OkHttpClient,
        json: Json,
        repository: ServerConfigRepository,
    ): SyncApi = HttpSyncApi(
        client = client,
        json = json,
        baseUrl = { repository.config.first()?.urls?.firstOrNull() },
    )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SyncBindingModule {

    @Binds
    @Singleton
    abstract fun bindTokenStore(store: KeystoreTokenStore): TokenStore
}
