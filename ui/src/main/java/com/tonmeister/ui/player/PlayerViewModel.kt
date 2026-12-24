package com.tonmeister.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tonmeister.domain.player.MusicSource
import com.tonmeister.domain.player.PlayerPreferences
import com.tonmeister.domain.player.PlayerView
import com.tonmeister.domain.player.SpectrumMonitor
import com.tonmeister.domain.spotify.SpotifyPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Fuente y modo elegidos para la pantalla de reproducción. */
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val preferences: PlayerPreferences, val spectrum: SpectrumMonitor, val spotify: SpotifyPlayer,
) : ViewModel() {
    /** Null hasta leer lo guardado: evita mostrar un instante el modo equivocado. */
    val prefs = preferences.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setSource(s: MusicSource) = viewModelScope.launch { preferences.setSource(s) }
    fun setView(v: PlayerView) = viewModelScope.launch { preferences.setView(v) }
    fun setSensitivity(v: Float) = viewModelScope.launch { preferences.setSpectrumSensitivity(v) }
}
