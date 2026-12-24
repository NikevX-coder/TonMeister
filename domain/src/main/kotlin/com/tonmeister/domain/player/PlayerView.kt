package com.tonmeister.domain.player

import kotlinx.coroutines.flow.Flow

/** Origen de lo que suena. Cada uno conserva su propia cola, sesión y estado. */
enum class MusicSource { LOCAL, SPOTIFY }

/** Modos de la pantalla de reproducción. */
enum class PlayerView { COVER, LYRICS, SPECTRUM }

data class PlayerPrefs(
    val source: MusicSource = MusicSource.LOCAL,
    val view: PlayerView = PlayerView.COVER,
    /** De 0 a 1; 0,5 es neutra. Solo cambia el dibujo, nunca el audio. */
    val spectrumSensitivity: Float = 0.5f,
)

interface PlayerPreferences {
    val prefs: Flow<PlayerPrefs>
    suspend fun setSource(source: MusicSource)
    suspend fun setView(view: PlayerView)
    suspend fun setSpectrumSensitivity(value: Float)
}

/** Espectro de la reproducción local. Solo analiza mientras alguien recoge [frames]. */
interface SpectrumMonitor {
    /** Alturas de 0 a 1, de graves a agudos. */
    fun frames(sensitivity: () -> Float): Flow<FloatArray>
}
