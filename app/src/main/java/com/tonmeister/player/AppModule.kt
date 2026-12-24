package com.tonmeister.player

import com.tonmeister.integrations.ApiClient
import com.tonmeister.integrations.SpotifyConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Named("userAgent")
    fun userAgent(): String = ApiClient.userAgent(BuildConfig.VERSION_NAME, BuildConfig.CONTACT)

    @Provides
    @Named("repository")
    fun repository(): String = BuildConfig.REPOSITORY

    @Provides
    fun spotify() = SpotifyConfig(BuildConfig.SPOTIFY_CLIENT_ID)
}
