package dev.benyamin.lethe.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.benyamin.lethe.data.download.AudioConverter
import dev.benyamin.lethe.data.download.ChaquopyDownloadEngine
import dev.benyamin.lethe.data.download.FfmpegKitConverter
import dev.benyamin.lethe.data.download.OkHttpThumbnailFetcher
import dev.benyamin.lethe.data.download.PreviewEngine
import dev.benyamin.lethe.data.download.ThumbnailFetcher
import dev.benyamin.lethe.data.download.TrackDownloadEngine
import dev.benyamin.lethe.work.DownloadScheduler
import dev.benyamin.lethe.work.WorkManagerDownloadScheduler
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DownloadModule {

    @Binds
    @Singleton
    abstract fun bindPreviewEngine(engine: ChaquopyDownloadEngine): PreviewEngine

    @Binds
    @Singleton
    abstract fun bindTrackDownloadEngine(engine: ChaquopyDownloadEngine): TrackDownloadEngine

    @Binds
    @Singleton
    abstract fun bindAudioConverter(converter: FfmpegKitConverter): AudioConverter

    @Binds
    @Singleton
    abstract fun bindThumbnailFetcher(fetcher: OkHttpThumbnailFetcher): ThumbnailFetcher

    @Binds
    @Singleton
    abstract fun bindDownloadScheduler(
        scheduler: WorkManagerDownloadScheduler,
    ): DownloadScheduler
}
