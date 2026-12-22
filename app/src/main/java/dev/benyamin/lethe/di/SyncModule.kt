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
import dev.benyamin.lethe.data.sync.AndroidConnectivitySyncObserver
import dev.benyamin.lethe.data.sync.AuthInterceptor
import dev.benyamin.lethe.data.sync.BlobApiFactory
import dev.benyamin.lethe.data.sync.BlobDownloader
import dev.benyamin.lethe.data.sync.BlobTransferClient
import dev.benyamin.lethe.data.sync.BlobUploader
import dev.benyamin.lethe.data.sync.ConnectivitySyncObserver
import dev.benyamin.lethe.data.sync.HttpSyncApiFactory
import dev.benyamin.lethe.data.sync.KeystoreTokenStore
import dev.benyamin.lethe.data.sync.MirrorGate
import dev.benyamin.lethe.data.sync.MirrorTrigger
import dev.benyamin.lethe.data.sync.MutationPusher
import dev.benyamin.lethe.data.sync.PendingSyncChanges
import dev.benyamin.lethe.data.sync.RoomPendingSyncChanges
import dev.benyamin.lethe.data.sync.ServerConfigRepository
import dev.benyamin.lethe.data.sync.SyncApiFactory
import dev.benyamin.lethe.data.sync.SyncEngine
import dev.benyamin.lethe.data.sync.SyncScheduler
import dev.benyamin.lethe.data.sync.SyncTrigger
import dev.benyamin.lethe.data.sync.SyncWorkEnqueuer
import dev.benyamin.lethe.data.sync.TokenStore
import dev.benyamin.lethe.data.sync.WorkManagerSyncEnqueuer
import dev.benyamin.lethe.work.MirrorScheduler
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
            // No call timeout: a blob download is one long call and must only
            // fail on a stalled socket, then resume from its partial file.
            .addInterceptor(AuthInterceptor(tokenStore))
            .build()

    @Provides
    @Singleton
    fun provideSyncApiFactory(
        client: OkHttpClient,
        json: Json,
    ): SyncApiFactory = HttpSyncApiFactory(client, json)

    @Provides
    @Singleton
    fun provideBlobApiFactory(
        client: OkHttpClient,
        json: Json,
    ): BlobApiFactory = HttpSyncApiFactory(client, json)

    @Provides
    @Singleton
    fun provideBlobUploader(client: BlobTransferClient): BlobUploader =
        BlobUploader { hash, file, onProgress -> client.upload(hash, file, onProgress) }

    @Provides
    @Singleton
    fun provideBlobDownloader(client: BlobTransferClient): BlobDownloader =
        BlobDownloader { hash, destination, onProgress ->
            client.download(hash, destination, onProgress)
        }

    @Provides
    @Singleton
    fun provideMirrorGate(config: ServerConfigRepository): MirrorGate =
        MirrorGate { config.config.first() != null && !config.authRevoked.first() }

    @Provides
    @Singleton
    fun provideMirrorTrigger(scheduler: MirrorScheduler): MirrorTrigger =
        object : MirrorTrigger {
            override fun request() = scheduler.enqueue()
            override fun cancel() = scheduler.cancel()
        }

    @Provides
    @Singleton
    fun provideSyncTrigger(scheduler: SyncScheduler): SyncTrigger =
        object : SyncTrigger {
            override fun request(foreground: Boolean) = scheduler.syncNow(foreground)
            override fun cancel() = scheduler.cancelNow()
        }

    @Provides
    @Singleton
    fun provideMutationPusher(engine: SyncEngine): MutationPusher =
        MutationPusher { mutations -> engine.push(mutations) }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SyncBindingModule {

    @Binds
    @Singleton
    abstract fun bindTokenStore(store: KeystoreTokenStore): TokenStore

    @Binds
    @Singleton
    abstract fun bindSyncWorkEnqueuer(enqueuer: WorkManagerSyncEnqueuer): SyncWorkEnqueuer

    @Binds
    @Singleton
    abstract fun bindConnectivityObserver(
        observer: AndroidConnectivitySyncObserver,
    ): ConnectivitySyncObserver

    @Binds
    @Singleton
    abstract fun bindPendingSyncChanges(changes: RoomPendingSyncChanges): PendingSyncChanges
}
