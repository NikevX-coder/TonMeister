package com.tonmeister.player

import com.tonmeister.domain.appearance.AppearanceRepository
import com.tonmeister.domain.audio.AudioEngineMonitor
import com.tonmeister.domain.audio.AudioProfileRepository
import com.tonmeister.domain.library.LibraryRepository
import com.tonmeister.domain.library.LibraryScanner
import com.tonmeister.domain.metadata.MetadataRepository
import com.tonmeister.domain.playback.AudioOutputs
import com.tonmeister.domain.playback.PlaybackController
import com.tonmeister.domain.player.PlayerPreferences
import com.tonmeister.domain.player.SpectrumMonitor
import com.tonmeister.ui.widget.Widgets
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Solo en Debug: permite a las pruebas preparar y observar la aplicación real. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface TestAccess {
    fun player(): PlaybackController
    fun library(): LibraryRepository
    fun metadata(): MetadataRepository
    fun scanner(): LibraryScanner
    fun audio(): AudioProfileRepository
    fun monitor(): AudioEngineMonitor
    fun spectrum(): SpectrumMonitor
    fun playerPrefs(): PlayerPreferences
    fun outputs(): AudioOutputs
    fun appearance(): AppearanceRepository
    fun widgets(): Widgets
}
