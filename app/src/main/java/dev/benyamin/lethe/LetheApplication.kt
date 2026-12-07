package dev.benyamin.lethe

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import dev.benyamin.lethe.data.library.RescanScheduler
import dev.benyamin.lethe.data.sync.SyncScheduler
import dev.benyamin.lethe.work.MirrorScheduler
import javax.inject.Inject

@HiltAndroidApp
class LetheApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var imageLoader: ImageLoader

    @Inject
    lateinit var rescanScheduler: RescanScheduler

    @Inject
    lateinit var syncScheduler: SyncScheduler

    @Inject
    lateinit var mirrorScheduler: MirrorScheduler

    override fun onCreate() {
        super.onCreate()
        rescanScheduler.enqueue()
        syncScheduler.schedulePeriodic()
        syncScheduler.observeConnectivity()
        syncScheduler.syncNow()
        mirrorScheduler.enqueue()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader
}
