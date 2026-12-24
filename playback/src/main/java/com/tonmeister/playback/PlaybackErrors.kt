package com.tonmeister.playback

import com.tonmeister.domain.playback.PlaybackError
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * El servicio salta la pista que falla y sigue, con lo que el error del reproductor desaparece enseguida.
 * Aquí permanece hasta que el usuario lo descarta. Servicio e interfaz comparten proceso.
 */
@Singleton
class PlaybackErrors @Inject constructor() {
    private val _last = MutableStateFlow<PlaybackError?>(null)
    val last = _last.asStateFlow()
    private var sequence = 0L

    fun report(kind: PlaybackError.Kind, title: String?) { _last.value = PlaybackError(kind, title, ++sequence) }
    fun dismiss() { _last.value = null }
}
