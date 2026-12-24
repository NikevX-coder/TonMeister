package com.tonmeister.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.tonmeister.data.audio.AudioProfileRepositoryImpl
import com.tonmeister.data.db.Migrations
import com.tonmeister.data.db.TonmeisterDatabase
import com.tonmeister.data.library.LibraryRepositoryImpl
import com.tonmeister.data.library.LibraryScannerImpl
import com.tonmeister.data.library.PlaylistRepositoryImpl
import com.tonmeister.data.prefs.AppearanceRepositoryImpl
import com.tonmeister.data.prefs.PlayerPreferencesImpl
import com.tonmeister.domain.appearance.AppearanceRepository
import com.tonmeister.data.prefs.QueueStoreImpl
import com.tonmeister.domain.audio.AudioProfileRepository
import com.tonmeister.domain.library.LibraryRepository
import com.tonmeister.domain.library.LibraryScanner
import com.tonmeister.domain.library.PlaylistRepository
import com.tonmeister.domain.playback.QueueStore
import com.tonmeister.domain.player.PlayerPreferences
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface DataModule {
    @Binds fun library(impl: LibraryRepositoryImpl): LibraryRepository
    @Binds fun playlists(impl: PlaylistRepositoryImpl): PlaylistRepository
    @Binds fun scanner(impl: LibraryScannerImpl): LibraryScanner
    @Binds fun audioProfiles(impl: AudioProfileRepositoryImpl): AudioProfileRepository
    @Binds fun queue(impl: QueueStoreImpl): QueueStore
    @Binds fun player(impl: PlayerPreferencesImpl): PlayerPreferences
    @Binds fun appearance(impl: AppearanceRepositoryImpl): AppearanceRepository

    companion object {
        @Provides @Singleton
        fun database(@ApplicationContext context: Context): TonmeisterDatabase =
            // Sin fallbackToDestructiveMigration: una migración ausente debe fallar, no borrar datos.
            Room.databaseBuilder(context, TonmeisterDatabase::class.java, "tonmeister.db")
                .addMigrations(*Migrations.all).build()

        @Provides fun libraryDao(db: TonmeisterDatabase) = db.library()
        @Provides fun scanDao(db: TonmeisterDatabase) = db.scan()
        @Provides fun playlistDao(db: TonmeisterDatabase) = db.playlists()
        @Provides fun queueDao(db: TonmeisterDatabase) = db.queue()
        @Provides fun audioProfileDao(db: TonmeisterDatabase) = db.audioProfiles()

        @Provides @Singleton
        fun preferences(@ApplicationContext context: Context): DataStore<Preferences> =
            PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }
    }
}
