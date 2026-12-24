package com.tonmeister.domain.playback

import kotlinx.coroutines.flow.StateFlow

/** Equipo DLNA de la red local. */
data class NetworkOutput(val id: String, val name: String, val model: String?)

enum class NetworkOutputError { NO_NETWORK, UNREACHABLE, LOST }

data class NetworkOutputs(
    val found: List<NetworkOutput> = emptyList(),
    val searching: Boolean = false,
    /** Dónde suena la biblioteca local. Null: en este dispositivo y sus salidas, Bluetooth incluido. */
    val active: NetworkOutput? = null,
    val connecting: NetworkOutput? = null,
    /** De 0 a 100. Null si el equipo no permite cambiarlo. */
    val volume: Int? = null,
    val error: NetworkOutputError? = null,
)

/**
 * Reproducción de la biblioteca local en equipos DLNA. El equipo recibe el archivo original y lo decodifica él mismo:
 * ni el ecualizador ni el espectro intervienen. La cola y la sesión multimedia siguen siendo las de siempre.
 */
interface AudioOutputs {
    val state: StateFlow<NetworkOutputs>
    /** Busca unos segundos. Solo se consulta la red cuando el usuario abre el selector o repite la búsqueda. */
    fun search()
    fun stopSearch()
    /** Null vuelve a este dispositivo. */
    fun select(output: NetworkOutput?)
    fun setVolume(value: Int)
    fun dismissError()
}
