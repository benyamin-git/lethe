package dev.benyamin.lethe.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.benyamin.lethe.data.device.DeviceRepository
import javax.inject.Qualifier

/** The stable local device ID used to attribute play events. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DeviceId

@Module
@InstallIn(SingletonComponent::class)
object DeviceModule {

    @Provides
    @DeviceId
    fun provideDeviceId(repository: DeviceRepository): String = repository.deviceId()
}
