package dev.benyamin.lethe.data.db

import android.content.Context
import androidx.room3.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideLetheDatabase(
        @ApplicationContext context: Context,
    ): LetheDatabase = Room.databaseBuilder(
        context,
        LetheDatabase::class.java,
        DATABASE_NAME,
    ).build()

    private const val DATABASE_NAME = "lethe.db"
}
