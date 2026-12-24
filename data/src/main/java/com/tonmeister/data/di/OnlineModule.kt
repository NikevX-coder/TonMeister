package com.tonmeister.data.di

import com.tonmeister.data.db.TonmeisterDatabase
import com.tonmeister.data.online.LyricsRepositoryImpl
import com.tonmeister.data.online.MetadataRepositoryImpl
import com.tonmeister.data.online.OnlineSettingsRepositoryImpl
import com.tonmeister.data.online.RoomResponseCache
import com.tonmeister.domain.lyrics.LyricsProvider
import com.tonmeister.domain.lyrics.LyricsRepository
import com.tonmeister.domain.metadata.ArtistImageProvider
import com.tonmeister.domain.metadata.CoverProvider
import com.tonmeister.domain.metadata.MetadataProvider
import com.tonmeister.domain.metadata.MetadataRepository
import com.tonmeister.domain.metadata.OnlineSettingsRepository
import com.tonmeister.data.online.SpotifyTokenStoreImpl
import com.tonmeister.domain.spotify.SpotifyTokenStore
import com.tonmeister.domain.update.ReleaseSource
import com.tonmeister.integrations.SpotifyConfig
import com.tonmeister.integrations.SpotifyWebApi
import com.tonmeister.integrations.ApiClient
import com.tonmeister.integrations.GitHubReleases
import com.tonmeister.integrations.CoverArtArchiveProvider
import com.tonmeister.integrations.LrclibProvider
import com.tonmeister.integrations.MusicBrainzProvider
import com.tonmeister.integrations.TheAudioDbProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
interface OnlineModule {
    @Binds fun metadata(impl: MetadataRepositoryImpl): MetadataRepository
    @Binds fun lyrics(impl: LyricsRepositoryImpl): LyricsRepository
    @Binds fun spotifyTokens(impl: SpotifyTokenStoreImpl): SpotifyTokenStore
    @Binds fun onlineSettings(impl: OnlineSettingsRepositoryImpl): OnlineSettingsRepository

    companion object {
        @Provides fun onlineDao(db: TonmeisterDatabase) = db.online()

        @Provides @Singleton
        fun api(cache: RoomResponseCache, @Named("userAgent") userAgent: String) = ApiClient(
            OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS)
                // Las redirecciones no pueden degradar la conexión de HTTPS a HTTP.
                .followSslRedirects(false).build(),
            userAgent, cache,
        )

        @Provides @Singleton fun musicBrainz(api: ApiClient): MetadataProvider = MusicBrainzProvider(api)
        @Provides @Singleton fun covers(api: ApiClient): CoverProvider = CoverArtArchiveProvider(api)
        @Provides @Singleton fun releases(api: ApiClient, @Named("repository") repository: String): ReleaseSource = GitHubReleases(api, repository)
        @Provides @Singleton
        fun spotify(api: ApiClient, config: SpotifyConfig, store: SpotifyTokenStore) = SpotifyWebApi(api, config, store)
        @Provides @Singleton fun lrclib(api: ApiClient): LyricsProvider = LrclibProvider(api)
        @Provides @Singleton
        fun audioDb(api: ApiClient, settings: OnlineSettingsRepositoryImpl): ArtistImageProvider = TheAudioDbProvider(api, settings::audioDbKey)
    }
}
